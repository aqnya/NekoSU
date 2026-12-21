// SPDX-License-Identifier: GPL-3.0-or-later
//
// resetprop: Magisk-compatible Android system property tool.
//
// Non-ro properties use the normal property_service path (__system_property_set).
// ro.* properties (and -n direct writes) are updated by mapping the backing
// property area file read-write and applying bionic's prop_area update/insert
// protocol.  Everything else (get/list/wait) uses bionic's public APIs.
#include "uapi/version.h"

#include <fcntl.h>
#include <linux/futex.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/system_properties.h>
#include <sys/xattr.h>
#include <unistd.h>

#include <algorithm>
#include <cctype>
#include <cerrno>
#include <chrono>
#include <climits>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <functional>
#include <map>
#include <optional>
#include <sstream>
#include <string>
#include <vector>

namespace
{

constexpr const char *kPropertyAreaDir = "/dev/__properties__/";
constexpr const char *kSerialAreaFileName = "properties_serial";
constexpr const char *kPropertyInfoFile = "/dev/__properties__/property_info";
constexpr const char *kPersistFile = "/data/property/persistent_properties";
constexpr const char *kSelinuxXattr = "security.selinux";

constexpr size_t kPropertyAreaHeaderSize = 128;
constexpr size_t kTrieNodeHeaderSize = 20;
constexpr size_t kPropInfoHeaderSize = 96;
constexpr size_t kValueMax = 92;

constexpr size_t kTrieNodePropOffset = 4;
constexpr size_t kTrieNodeLeftOffset = 8;
constexpr size_t kTrieNodeRightOffset = 12;
constexpr size_t kTrieNodeChildrenOffset = 16;
constexpr size_t kPropInfoValueOffset = 4;
constexpr size_t kPropInfoLongOffsetOffset = 4 + 56;

constexpr char kLongLegacyError[] = "Must use __system_property_read_callback() to read";
constexpr size_t kLongLegacyErrorLength = sizeof(kLongLegacyError) - 1;

constexpr uint32_t kPropertyAreaMagic = 0x504f5250;
constexpr uint32_t kPropertyAreaVersion = 0xfc6ed0ab;
constexpr uint32_t kLongFlag = 1u << 16;
constexpr uint32_t kSerialCounterMask = 0x00ffffffu;
constexpr uint32_t kSerialCounterWithoutLongMask = kSerialCounterMask & ~kLongFlag;

// ── Small helpers ────────────────────────────────────────────────────────────

size_t AlignUp4(size_t value)
{
	return (value + 3) & ~static_cast<size_t>(3);
}

bool CheckedRange(size_t offset, size_t length, size_t size)
{
	return offset <= size && length <= size - offset;
}

uint32_t LoadU32(const void *address)
{
	return __atomic_load_n(static_cast<const uint32_t *>(address), __ATOMIC_RELAXED);
}
void StoreU32(void *address, uint32_t value)
{
	__atomic_store_n(static_cast<uint32_t *>(address), value, __ATOMIC_RELAXED);
}
uint32_t LoadPublishedU32(const void *address)
{
	return __atomic_load_n(static_cast<const uint32_t *>(address), __ATOMIC_ACQUIRE);
}
void StorePublishedU32(void *address, uint32_t value)
{
	__atomic_store_n(static_cast<uint32_t *>(address), value, __ATOMIC_RELEASE);
}

void WakeFutex(uint32_t *address)
{
	syscall(SYS_futex, address, FUTEX_WAKE, INT_MAX, nullptr, nullptr, 0);
}

void BumpAreaSerial(uint32_t *serial)
{
	if (serial == nullptr)
		return;
	uint32_t previous = __atomic_load_n(serial, __ATOMIC_RELAXED);
	__atomic_store_n(serial, previous + 1, __ATOMIC_RELEASE);
	WakeFutex(serial);
}

std::string Trim(const std::string &value)
{
	size_t begin = 0;
	while (begin < value.size() && std::isspace(static_cast<unsigned char>(value[begin]))) {
		++begin;
	}
	size_t end = value.size();
	while (end > begin && std::isspace(static_cast<unsigned char>(value[end - 1]))) {
		--end;
	}
	return value.substr(begin, end - begin);
}

bool StartsWith(const std::string &value, const char *prefix)
{
	return value.rfind(prefix, 0) == 0;
}

bool IsPropertyAreaFile(const std::string &path)
{
	constexpr size_t prefixLength = sizeof(kPropertyAreaDir) - 1;
	return path.size() > prefixLength && path.compare(0, prefixLength, kPropertyAreaDir) == 0;
}

std::string SerialAreaPath()
{
	return std::string(kPropertyAreaDir) + kSerialAreaFileName;
}

// ── Read-only access through bionic ──────────────────────────────────────────

bool ReadPropertyValue(const std::string &name, std::string *value)
{
	const prop_info *info = __system_property_find(name.c_str());
	if (info == nullptr)
		return false;
	std::string result;
	__system_property_read_callback(
		info,
		[](void *cookie, const char *, const char *propValue, uint32_t) {
			*static_cast<std::string *>(cookie) = propValue ? propValue : "";
		},
		&result);
	*value = std::move(result);
	return true;
}

void ShowAllProperties(bool show_context,
		       const std::function<std::string(const std::string &)> &get_context)
{
	std::vector<std::pair<std::string, std::string>> properties;
	__system_property_foreach(
		[](const prop_info *info, void *cookie) {
			__system_property_read_callback(
				info,
				[](void *raw, const char *name, const char *value, uint32_t) {
					auto *props = reinterpret_cast<
						std::vector<std::pair<std::string, std::string>> *>(
						raw);
					props->emplace_back(name ? name : "", value ? value : "");
				},
				cookie);
		},
		&properties);
	std::sort(properties.begin(), properties.end());
	for (const auto &[name, value] : properties) {
		if (show_context) {
			std::printf("[%s]: [%s]\n", name.c_str(), get_context(name).c_str());
		} else {
			std::printf("[%s]: [%s]\n", name.c_str(), value.c_str());
		}
	}
}

// ── Minimal property context parser (/dev/__properties__/property_info) ─────

class PropertyContexts {
    public:
	bool Load()
	{
		if (loaded_)
			return ok_;
		loaded_ = true;
		std::ifstream file(kPropertyInfoFile, std::ios::binary);
		if (!file)
			return false;
		file.seekg(0, std::ios::end);
		std::streamoff size = file.tellg();
		if (size < 24)
			return false;
		file.seekg(0, std::ios::beg);
		data_.resize(static_cast<size_t>(size));
		if (!file.read(reinterpret_cast<char *>(data_.data()), size))
			return false;
		ok_ = true;
		return true;
	}

	std::string ContextForName(const std::string &name) const
	{
		uint32_t ret = ~0u;
		const char *remaining = name.c_str();
		size_t node = ReadU32(20);
		if (node == ~0u)
			return kDefaultContext;
		for (;;) {
			uint32_t node_ctx = NodeContextIndex(node);
			if (node_ctx != ~0u)
				ret = node_ctx;
			CheckPrefix(remaining, node, &ret);
			const char *dot = std::strchr(remaining, '.');
			if (dot == nullptr)
				break;
			size_t piece_len = static_cast<size_t>(dot - remaining);
			size_t child = 0;
			if (!FindChild(node, remaining, piece_len, &child))
				break;
			node = child;
			remaining = dot + 1;
		}
		uint32_t n = ReadU32(node + 20);
		uint32_t arr = ReadU32(node + 24);
		if (n != ~0u && arr != ~0u) {
			for (uint32_t i = 0; i < n; ++i) {
				uint32_t pe = ReadU32(arr + i * 4);
				if (pe == ~0u)
					break;
				const char *exact = ReadCStr(ReadU32(pe));
				if (exact != nullptr && std::strcmp(exact, remaining) == 0) {
					uint32_t ctx = ReadU32(pe + 8);
					if (ctx != ~0u)
						ret = ctx;
					break;
				}
			}
		}
		CheckPrefix(remaining, node, &ret);
		if (ret == ~0u)
			return kDefaultContext;
		const char *ctx = ContextString(ret);
		return ctx ? ctx : kDefaultContext;
	}

	std::vector<std::string> ListContexts() const
	{
		std::vector<std::string> out;
		uint32_t n = NumContexts();
		for (uint32_t i = 0; i < n; ++i) {
			const char *ctx = ContextString(i);
			if (ctx)
				out.emplace_back(ctx);
		}
		return out;
	}

	std::string PathForContext(const std::string &context) const
	{
		return std::string(kPropertyAreaDir) + context;
	}

    private:
	static constexpr const char *kDefaultContext = "u:object_r:default_prop:s0";

	uint32_t ReadU32(size_t off) const
	{
		if (off + 4 > data_.size())
			return ~0u;
		uint32_t v = 0;
		std::memcpy(&v, data_.data() + off, 4);
		return v;
	}
	const char *ReadCStr(size_t off) const
	{
		if (off == ~0u || off >= data_.size())
			return nullptr;
		return reinterpret_cast<const char *>(data_.data() + off);
	}
	uint32_t NumContexts() const
	{
		uint32_t ctx = ReadU32(12);
		return ctx == ~0u ? 0 : ReadU32(ctx);
	}
	const char *ContextString(uint32_t index) const
	{
		uint32_t ctx = ReadU32(12);
		if (ctx == ~0u)
			return nullptr;
		return ReadCStr(ReadU32(ctx + 4 + index * 4));
	}
	uint32_t NodeContextIndex(size_t node) const
	{
		uint32_t pe = ReadU32(node);
		return pe == ~0u ? ~0u : ReadU32(pe + 8);
	}
	void CheckPrefix(const char *remaining, size_t node, uint32_t *ctx) const
	{
		uint32_t n = ReadU32(node + 12);
		if (n == 0 || n == ~0u)
			return;
		uint32_t arr = ReadU32(node + 16);
		if (arr == ~0u)
			return;
		size_t rem_len = std::strlen(remaining);
		for (uint32_t i = 0; i < n; ++i) {
			uint32_t pe = ReadU32(arr + i * 4);
			if (pe == ~0u)
				return;
			uint32_t plen = ReadU32(pe + 4);
			const char *pname = ReadCStr(ReadU32(pe));
			if (pname == nullptr || plen == ~0u || plen > rem_len)
				continue;
			if (std::strncmp(pname, remaining, plen) == 0) {
				uint32_t c = ReadU32(pe + 8);
				if (c != ~0u)
					*ctx = c;
				return;
			}
		}
	}
	bool FindChild(size_t node, const char *name, size_t namelen, size_t *out) const
	{
		uint32_t n = ReadU32(node + 4);
		if (n == 0 || n == ~0u)
			return false;
		int lo = 0;
		int hi = static_cast<int>(n) - 1;
		while (lo <= hi) {
			int mid = (lo + hi) / 2;
			uint32_t arr = ReadU32(node + 8);
			uint32_t child = ReadU32(arr + static_cast<uint32_t>(mid) * 4);
			uint32_t pe = ReadU32(child);
			const char *child_name = ReadCStr(ReadU32(pe));
			if (child_name == nullptr)
				return false;
			int cmp = std::strncmp(child_name, name, namelen);
			if (cmp == 0 && child_name[namelen] != '\0')
				cmp = 1;
			if (cmp == 0) {
				*out = child;
				return true;
			}
			if (cmp < 0) {
				lo = mid + 1;
			} else {
				hi = mid - 1;
			}
		}
		return false;
	}

	bool loaded_ = false;
	bool ok_ = false;
	std::vector<uint8_t> data_;
};

// ── Direct property area writer ──────────────────────────────────────────────

struct Mapping {
	uintptr_t start = 0;
	uintptr_t end = 0;
	uint64_t offset = 0;
	std::string path;
};

bool ParseSelfMaps(std::vector<Mapping> &mappings)
{
	std::ifstream maps("/proc/self/maps");
	if (!maps)
		return false;
	std::string line;
	while (std::getline(maps, line)) {
		std::istringstream fields(line);
		std::string range, permissions, offset, device, inode;
		if (!(fields >> range >> permissions >> offset >> device >> inode)) {
			continue;
		}
		unsigned long start = 0;
		unsigned long end = 0;
		if (std::sscanf(range.c_str(), "%lx-%lx", &start, &end) != 2)
			continue;
		std::string path;
		std::getline(fields, path);
		size_t begin = path.find_first_not_of(" \t");
		if (begin == std::string::npos)
			continue;
		Mapping mapping;
		mapping.start = static_cast<uintptr_t>(start);
		mapping.end = static_cast<uintptr_t>(end);
		mapping.offset = std::strtoull(offset.c_str(), nullptr, 16);
		mapping.path = path.substr(begin);
		mappings.push_back(std::move(mapping));
	}
	return true;
}

const Mapping *FindMapping(const std::vector<Mapping> &mappings, const void *address)
{
	uintptr_t value = reinterpret_cast<uintptr_t>(address);
	for (const auto &mapping : mappings) {
		if (value >= mapping.start && value < mapping.end)
			return &mapping;
	}
	return nullptr;
}

class WritableMapping {
    public:
	WritableMapping() = default;
	WritableMapping(const WritableMapping &) = delete;
	WritableMapping &operator=(const WritableMapping &) = delete;
	~WritableMapping()
	{
		Reset();
	}

	bool Open(const std::string &path, std::string *error)
	{
		Reset();
		int fd = open(path.c_str(), O_RDWR | O_CLOEXEC | O_NOFOLLOW);
		if (fd < 0) {
			*error = "cannot open " + path + " read-write: " + std::strerror(errno);
			return false;
		}
		struct stat status{};
		if (fstat(fd, &status) < 0) {
			int saved = errno;
			close(fd);
			*error = "cannot stat " + path + ": " + std::strerror(saved);
			return false;
		}
		if (!S_ISREG(status.st_mode) ||
		    status.st_size <
			    static_cast<off_t>(kPropertyAreaHeaderSize + kTrieNodeHeaderSize)) {
			close(fd);
			*error = path + " is not a property area";
			return false;
		}
		size_t size = static_cast<size_t>(status.st_size);
		void *memory = mmap(nullptr, size, PROT_READ | PROT_WRITE, MAP_SHARED, fd, 0);
		int saved = errno;
		close(fd);
		if (memory == MAP_FAILED) {
			*error = "cannot map " + path + " writable: " + std::strerror(saved);
			return false;
		}
		address_ = static_cast<uint8_t *>(memory);
		size_ = size;
		return true;
	}

	uint8_t *Data() const
	{
		return address_;
	}
	size_t Size() const
	{
		return size_;
	}

    private:
	void Reset()
	{
		if (address_ != nullptr) {
			munmap(address_, size_);
			address_ = nullptr;
			size_ = 0;
		}
	}
	uint8_t *address_ = nullptr;
	size_t size_ = 0;
};

bool ValidatePropertyArea(const uint8_t *area, size_t size, std::string *error)
{
	if (size < kPropertyAreaHeaderSize + kTrieNodeHeaderSize) {
		*error = "property area is too small";
		return false;
	}
	if (LoadU32(area + 8) != kPropertyAreaMagic || LoadU32(area + 12) != kPropertyAreaVersion) {
		*error = "invalid property area header (broken magic/version)";
		return false;
	}
	return true;
}

bool HasDirtyBackupArea(const uint8_t *area, size_t dataSize)
{
	if (dataSize < kTrieNodeHeaderSize)
		return false;
	const uint8_t *root = area + kPropertyAreaHeaderSize;
	uint32_t children = LoadU32(root + kTrieNodeChildrenOffset);
	if (children == kTrieNodeHeaderSize)
		return false;
	if (children == 0) {
		return LoadU32(area) == kTrieNodeHeaderSize + kValueMax;
	}
	return true;
}

bool AllocateData(uint8_t *area, size_t dataSize, size_t size, uint32_t *offset, std::string *error)
{
	size_t aligned = AlignUp4(size);
	uint32_t used = LoadU32(area);
	if (used > dataSize || aligned > dataSize - used) {
		*error = "property area is full";
		return false;
	}
	*offset = used;
	StoreU32(area, static_cast<uint32_t>(used + aligned));
	std::memset(area + kPropertyAreaHeaderSize + *offset, 0, aligned);
	return true;
}

void InitTrieNode(uint8_t *area, uint32_t offset, const char *name, size_t nameLength)
{
	uint8_t *node = area + kPropertyAreaHeaderSize + offset;
	StoreU32(node, static_cast<uint32_t>(nameLength));
	StoreU32(node + kTrieNodePropOffset, 0);
	StoreU32(node + kTrieNodeLeftOffset, 0);
	StoreU32(node + kTrieNodeRightOffset, 0);
	StoreU32(node + kTrieNodeChildrenOffset, 0);
	std::memcpy(node + kTrieNodeHeaderSize, name, nameLength);
}

uint32_t LoadTriePointer(const uint8_t *area, uint32_t nodeOffset, size_t fieldOffset)
{
	return LoadPublishedU32(area + kPropertyAreaHeaderSize + nodeOffset + fieldOffset);
}
void StoreTriePointer(uint8_t *area, uint32_t nodeOffset, size_t fieldOffset, uint32_t value)
{
	StorePublishedU32(area + kPropertyAreaHeaderSize + nodeOffset + fieldOffset, value);
}

int CompareNamePart(const char *one, size_t oneLength, const char *two, size_t twoLength)
{
	if (oneLength < twoLength)
		return -1;
	if (oneLength > twoLength)
		return 1;
	if (oneLength == 0)
		return 0;
	return std::strncmp(one, two, oneLength);
}

bool FindTrieNode(uint8_t *area, size_t dataSize, uint32_t rootOffset, const char *name,
		  size_t nameLength, bool allocate, uint32_t *result, std::string *error)
{
	uint32_t current = rootOffset;
	for (;;) {
		if (!CheckedRange(current, kTrieNodeHeaderSize, dataSize)) {
			*error = "corrupted property trie (node offset out of range)";
			return false;
		}
		uint32_t nodeNameLength = LoadU32(area + kPropertyAreaHeaderSize + current);
		if (!CheckedRange(current + kTrieNodeHeaderSize, nodeNameLength, dataSize)) {
			*error = "corrupted property trie (node name out of range)";
			return false;
		}
		const char *nodeName = reinterpret_cast<const char *>(
			area + kPropertyAreaHeaderSize + current + kTrieNodeHeaderSize);
		int comparison = CompareNamePart(name, nameLength, nodeName, nodeNameLength);
		if (comparison == 0) {
			*result = current;
			return true;
		}
		size_t field = comparison < 0 ? kTrieNodeLeftOffset : kTrieNodeRightOffset;
		uint32_t child = LoadTriePointer(area, current, field);
		if (child != 0) {
			current = child;
			continue;
		}
		if (!allocate) {
			*error = "property not found";
			return false;
		}
		uint32_t created = 0;
		if (!AllocateData(area, dataSize, kTrieNodeHeaderSize + nameLength + 1, &created,
				  error)) {
			return false;
		}
		InitTrieNode(area, created, name, nameLength);
		StoreTriePointer(area, current, field, created);
		*result = created;
		return true;
	}
}

bool UpdatePropInfo(uint8_t *area, size_t areaSize, uint32_t dataOffset, const std::string &name,
		    const std::string &value, uint32_t *areaSerial, bool *need_rebuild,
		    std::string *error)
{
	size_t dataSize = areaSize - kPropertyAreaHeaderSize;
	if (!CheckedRange(dataOffset, kPropInfoHeaderSize + 1, dataSize)) {
		*error = "corrupted property area (prop_info offset out of range)";
		return false;
	}
	uint8_t *prop = area + kPropertyAreaHeaderSize + dataOffset;
	const char *propName = reinterpret_cast<const char *>(prop + kPropInfoHeaderSize);
	size_t nameLimit = dataSize - dataOffset - kPropInfoHeaderSize;
	size_t propNameLength = strnlen(propName, nameLimit);
	if (propNameLength == 0 || propNameLength == nameLimit) {
		*error = "corrupted property area (unterminated property name)";
		return false;
	}
	if (propNameLength != name.size() || std::memcmp(propName, name.data(), name.size()) != 0) {
		*error = "property area lookup mismatch for \"" + name + "\"";
		return false;
	}

	size_t valueLength = value.size();
	bool longValue = valueLength >= kValueMax;
	if (longValue && std::strncmp(propName, "ro.", 3) != 0) {
		*error = "values longer than " + std::to_string(kValueMax - 1) +
			 " bytes are only supported for ro. properties";
		return false;
	}

	uint32_t *serial = reinterpret_cast<uint32_t *>(prop);
	uint32_t oldSerial = LoadU32(serial);
	bool oldLong = (oldSerial & kLongFlag) != 0;
	if (need_rebuild != nullptr)
		*need_rebuild = oldLong || longValue;

	uint32_t longValueOffset = 0;
	bool reuseLongStorage = false;
	if (longValue && oldLong) {
		uint32_t previousRelative = LoadU32(prop + kPropInfoLongOffsetOffset);
		size_t minimumRelative = kPropInfoHeaderSize + propNameLength + 1;
		if (previousRelative >= minimumRelative && previousRelative <= dataSize &&
		    dataOffset <= dataSize - previousRelative) {
			size_t previousOffset = static_cast<size_t>(dataOffset) + previousRelative;
			const char *previousValue = reinterpret_cast<const char *>(
				area + kPropertyAreaHeaderSize + previousOffset);
			size_t previousLength = strnlen(previousValue, dataSize - previousOffset);
			if (previousLength < dataSize - previousOffset &&
			    valueLength <= previousLength) {
				reuseLongStorage = true;
				longValueOffset = static_cast<uint32_t>(previousOffset);
			}
		}
	}
	if (longValue && !reuseLongStorage) {
		if (!AllocateData(area, dataSize, valueLength + 1, &longValueOffset, error)) {
			return false;
		}
	}
	if (longValue) {
		uint8_t *storage = area + kPropertyAreaHeaderSize + longValueOffset;
		std::memcpy(storage, value.data(), valueLength);
		storage[valueLength] = '\0';
	}

	if (HasDirtyBackupArea(area, dataSize)) {
		size_t oldLength = oldSerial >> 24;
		if (oldLength >= kValueMax)
			oldLength = kValueMax - 1;
		std::memcpy(area + kPropertyAreaHeaderSize + kTrieNodeHeaderSize,
			    prop + kPropInfoValueOffset, oldLength + 1);
	}
	__atomic_thread_fence(__ATOMIC_RELEASE);

	uint32_t dirtySerial = oldSerial | 1u;
	StoreU32(serial, dirtySerial);

	std::memset(prop + kPropInfoValueOffset, 0, kValueMax);
	if (longValue) {
		std::memcpy(prop + kPropInfoValueOffset, kLongLegacyError,
			    sizeof(kLongLegacyError));
		StoreU32(prop + kPropInfoLongOffsetOffset, longValueOffset - dataOffset);
	} else {
		std::memcpy(prop + kPropInfoValueOffset, value.data(), valueLength);
	}
	__atomic_thread_fence(__ATOMIC_RELEASE);

	uint32_t serialLength = longValue ? static_cast<uint32_t>(kLongLegacyErrorLength) :
					    static_cast<uint32_t>(valueLength);
	uint32_t lengthFlags = (serialLength << 24) | (longValue ? kLongFlag : 0u);
	StoreU32(serial, lengthFlags | ((dirtySerial + 1) & kSerialCounterWithoutLongMask));
	WakeFutex(serial);
	BumpAreaSerial(areaSerial);

	__atomic_thread_fence(__ATOMIC_RELEASE);
	StoreU32(serial, lengthFlags | ((dirtySerial & ~1u) & kSerialCounterWithoutLongMask));
	return true;
}

bool InsertPropInfo(uint8_t *area, size_t areaSize, const std::string &name,
		    const std::string &value, uint32_t *areaSerial, bool *need_rebuild,
		    std::string *error)
{
	size_t dataSize = areaSize - kPropertyAreaHeaderSize;
	uint32_t current = 0;
	const char *remaining = name.data();
	size_t remainingLength = name.size();
	for (;;) {
		size_t partLength = remainingLength;
		bool wantSubtree = false;
		for (size_t i = 0; i < remainingLength; ++i) {
			if (remaining[i] == '.') {
				partLength = i;
				wantSubtree = true;
				break;
			}
		}
		if (partLength == 0) {
			*error = "invalid property name";
			return false;
		}
		uint32_t children = LoadTriePointer(area, current, kTrieNodeChildrenOffset);
		if (children == 0) {
			if (!AllocateData(area, dataSize, kTrieNodeHeaderSize + partLength + 1,
					  &children, error)) {
				return false;
			}
			InitTrieNode(area, children, remaining, partLength);
			StoreTriePointer(area, current, kTrieNodeChildrenOffset, children);
		}
		uint32_t node = 0;
		if (!FindTrieNode(area, dataSize, children, remaining, partLength, true, &node,
				  error)) {
			return false;
		}
		current = node;
		if (!wantSubtree)
			break;
		remaining += partLength + 1;
		remainingLength -= partLength + 1;
	}

	uint32_t existing = LoadTriePointer(area, current, kTrieNodePropOffset);
	if (existing != 0) {
		return UpdatePropInfo(area, areaSize, existing, name, value, areaSerial,
				      need_rebuild, error);
	}

	uint32_t propOffset = 0;
	if (!AllocateData(area, dataSize, kPropInfoHeaderSize + name.size() + 1, &propOffset,
			  error)) {
		return false;
	}
	bool longValue = value.size() >= kValueMax;
	if (need_rebuild != nullptr)
		*need_rebuild = longValue;
	uint32_t longValueOffset = 0;
	if (longValue) {
		if (std::strncmp(name.data(), "ro.", 3) != 0) {
			*error = "values longer than " + std::to_string(kValueMax - 1) +
				 " bytes are only supported for ro. properties";
			return false;
		}
		if (!AllocateData(area, dataSize, value.size() + 1, &longValueOffset, error)) {
			return false;
		}
	}

	uint8_t *prop = area + kPropertyAreaHeaderSize + propOffset;
	std::memcpy(prop + kPropInfoHeaderSize, name.data(), name.size());
	uint32_t serial = 0;
	if (longValue) {
		uint8_t *storage = area + kPropertyAreaHeaderSize + longValueOffset;
		std::memcpy(storage, value.data(), value.size());
		std::memcpy(prop + kPropInfoValueOffset, kLongLegacyError,
			    sizeof(kLongLegacyError));
		StoreU32(prop + kPropInfoLongOffsetOffset, longValueOffset - propOffset);
		serial = (static_cast<uint32_t>(kLongLegacyErrorLength) << 24) | kLongFlag;
	} else {
		std::memcpy(prop + kPropInfoValueOffset, value.data(), value.size());
		serial = static_cast<uint32_t>(value.size()) << 24;
	}
	StoreU32(prop, serial);
	__atomic_thread_fence(__ATOMIC_RELEASE);
	StoreTriePointer(area, current, kTrieNodePropOffset, propOffset);
	BumpAreaSerial(areaSerial);
	return true;
}

bool IsValidPropertyName(const std::string &name, std::string *error)
{
	if (name.empty()) {
		*error = "property name is empty";
		return false;
	}
	if (name.front() == '.' || name.back() == '.') {
		*error = "property name must not start or end with '.'";
		return false;
	}
	for (size_t i = 0; i < name.size(); ++i) {
		char character = name[i];
		if (character == '.') {
			if (name[i - 1] == '.') {
				*error = "property name must not contain \"..\"";
				return false;
			}
			continue;
		}
		if (character == '_' || character == '-' || character == '@' || character == ':') {
			continue;
		}
		if ((character >= 'a' && character <= 'z') ||
		    (character >= 'A' && character <= 'Z') ||
		    (character >= '0' && character <= '9')) {
			continue;
		}
		*error = "illegal character in property name";
		return false;
	}
	if (StartsWith(name, "ctl.")) {
		*error = "ctl.* properties are handled by init and cannot be set directly";
		return false;
	}
	return true;
}

// ── Persistent properties (protobuf) ─────────────────────────────────────────

bool ReadWholeFile(const char *path, std::string &out)
{
	int fd = open(path, O_RDONLY | O_CLOEXEC | O_NOFOLLOW);
	if (fd < 0)
		return false;
	out.clear();
	char buffer[4096];
	ssize_t n;
	while ((n = read(fd, buffer, sizeof(buffer))) > 0) {
		out.append(buffer, static_cast<size_t>(n));
	}
	close(fd);
	return n >= 0;
}

bool ReadVarint(const std::string &bytes, size_t &pos, uint64_t &out)
{
	out = 0;
	int shift = 0;
	while (pos < bytes.size() && shift < 64) {
		uint8_t c = static_cast<uint8_t>(bytes[pos++]);
		out |= static_cast<uint64_t>(c & 0x7f) << shift;
		if ((c & 0x80) == 0)
			return true;
		shift += 7;
	}
	return false;
}

void WriteVarint(std::string &out, uint64_t value)
{
	while (value >= 0x80) {
		out.push_back(static_cast<char>((value & 0x7f) | 0x80));
		value >>= 7;
	}
	out.push_back(static_cast<char>(value));
}

struct PersistProp {
	std::string name;
	std::string value;
};

std::vector<PersistProp> LoadPersistentProperties()
{
	std::string data;
	if (!ReadWholeFile(kPersistFile, data))
		return {};
	std::map<std::string, std::string> props;
	size_t pos = 0;
	while (pos < data.size()) {
		uint64_t tag;
		if (!ReadVarint(data, pos, tag) || (tag >> 3) != 1 || (tag & 7) != 2) {
			break;
		}
		uint64_t len;
		if (!ReadVarint(data, pos, len) || len > data.size() - pos)
			break;
		std::string sub = data.substr(pos, static_cast<size_t>(len));
		pos += static_cast<size_t>(len);
		std::string name;
		std::string value;
		bool has_name = false;
		bool has_value = false;
		size_t sp = 0;
		while (sp < sub.size()) {
			uint64_t stag;
			if (!ReadVarint(sub, sp, stag) || (stag & 7) != 2)
				break;
			uint64_t slen;
			if (!ReadVarint(sub, sp, slen) || slen > sub.size() - sp)
				break;
			std::string str = sub.substr(sp, static_cast<size_t>(slen));
			sp += static_cast<size_t>(slen);
			uint32_t field = static_cast<uint32_t>(stag >> 3);
			if (field == 1) {
				name = std::move(str);
				has_name = true;
			} else if (field == 2) {
				value = std::move(str);
				has_value = true;
			}
		}
		if (has_name && has_value)
			props[name] = value;
	}
	std::vector<PersistProp> out;
	for (auto &[name, value] : props)
		out.push_back(PersistProp{ name, value });
	return out;
}

bool WritePersistentProperties(const std::vector<PersistProp> &props)
{
	std::string out;
	for (const auto &p : props) {
		std::string sub;
		sub.push_back(0x0a);
		WriteVarint(sub, p.name.size());
		sub += p.name;
		sub.push_back(0x12);
		WriteVarint(sub, p.value.size());
		sub += p.value;
		out.push_back(0x0a);
		WriteVarint(out, sub.size());
		out += sub;
	}
	char label[256];
	ssize_t label_len = lgetxattr(kPersistFile, kSelinuxXattr, label, sizeof(label));
	std::string tmp = std::string(kPersistFile) + ".tmp";
	int fd = open(tmp.c_str(), O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0600);
	if (fd < 0)
		return false;
	size_t off = 0;
	while (off < out.size()) {
		ssize_t n = write(fd, out.data() + off, out.size() - off);
		if (n <= 0) {
			close(fd);
			unlink(tmp.c_str());
			return false;
		}
		off += static_cast<size_t>(n);
	}
	fsync(fd);
	close(fd);
	if (rename(tmp.c_str(), kPersistFile) != 0) {
		unlink(tmp.c_str());
		return false;
	}
	if (label_len > 0) {
		lsetxattr(kPersistFile, kSelinuxXattr, label, static_cast<size_t>(label_len), 0);
	}
	return true;
}

bool WritePersistentProperty(const std::string &name, const std::string &value)
{
	auto props = LoadPersistentProperties();
	bool found = false;
	for (auto &p : props) {
		if (p.name == name) {
			p.value = value;
			found = true;
			break;
		}
	}
	if (!found)
		props.push_back(PersistProp{ name, value });
	return WritePersistentProperties(props);
}

bool DeletePersistentProperty(const std::string &name)
{
	auto props = LoadPersistentProperties();
	size_t before = props.size();
	props.erase(std::remove_if(props.begin(), props.end(),
				   [&](const PersistProp &p) { return p.name == name; }),
		    props.end());
	if (props.size() == before)
		return true;
	return WritePersistentProperties(props);
}

// ── Property operations ──────────────────────────────────────────────────────

bool SetPropertyDirect(const std::string &name, const std::string &value, bool *need_rebuild,
		       std::string *error)
{
	const prop_info *info = __system_property_find(name.c_str());
	std::string areaPath;
	uint32_t dataOffset = 0;
	if (info != nullptr) {
		std::vector<Mapping> maps;
		if (!ParseSelfMaps(maps)) {
			*error = "cannot read /proc/self/maps";
			return false;
		}
		const Mapping *areaMapping = FindMapping(maps, info);
		if (areaMapping == nullptr || !IsPropertyAreaFile(areaMapping->path) ||
		    areaMapping->offset != 0) {
			*error = "cannot locate the property area backing \"" + name + "\"";
			return false;
		}
		uintptr_t infoAddress = reinterpret_cast<uintptr_t>(info);
		if (infoAddress < areaMapping->start + kPropertyAreaHeaderSize) {
			*error = "property area mapping is inconsistent";
			return false;
		}
		dataOffset = static_cast<uint32_t>(infoAddress - areaMapping->start -
						   kPropertyAreaHeaderSize);
		areaPath = areaMapping->path;
	} else {
		PropertyContexts contexts;
		if (!contexts.Load()) {
			*error = "cannot read property contexts";
			return false;
		}
		areaPath = contexts.PathForContext(contexts.ContextForName(name));
	}

	WritableMapping area;
	if (!area.Open(areaPath, error) || !ValidatePropertyArea(area.Data(), area.Size(), error)) {
		return false;
	}
	WritableMapping serialArea;
	if (!serialArea.Open(SerialAreaPath(), error) ||
	    !ValidatePropertyArea(serialArea.Data(), serialArea.Size(), error)) {
		return false;
	}
	uint32_t *areaSerial = reinterpret_cast<uint32_t *>(serialArea.Data() + 4);

	bool updated = false;
	if (info != nullptr) {
		updated = UpdatePropInfo(area.Data(), area.Size(), dataOffset, name, value,
					 areaSerial, need_rebuild, error);
	} else {
		updated = InsertPropInfo(area.Data(), area.Size(), name, value, areaSerial,
					 need_rebuild, error);
	}
	if (!updated)
		return false;

	std::string actual;
	if (!ReadPropertyValue(name, &actual)) {
		*error = "property \"" + name + "\" disappeared after the update";
		return false;
	}
	if (actual != value) {
		*error = "verification failed for \"" + name + "\": expected \"" + value +
			 "\", got \"" + actual + "\"";
		return false;
	}
	return true;
}

bool SetProperty(const std::string &name, const std::string &value, bool skip_svc,
		 bool *need_rebuild, std::string *error)
{
	if (need_rebuild != nullptr)
		*need_rebuild = false;
	if (!IsValidPropertyName(name, error))
		return false;
	bool is_ro = StartsWith(name, "ro.");
	if (!is_ro && value.size() >= kValueMax) {
		*error = "values longer than " + std::to_string(kValueMax - 1) +
			 " bytes are only supported for ro. properties";
		return false;
	}
	if (!is_ro && !skip_svc) {
		errno = 0;
		int result = __system_property_set(name.c_str(), value.c_str());
		if (result != 0) {
			*error = "property service rejected \"" + name + "\"";
			if (errno != 0) {
				*error += ": ";
				*error += std::strerror(errno);
			}
			return false;
		}
		return true;
	}
	return SetPropertyDirect(name, value, need_rebuild, error);
}

bool DeleteProperty(const std::string &name, std::string *error)
{
	const prop_info *info = __system_property_find(name.c_str());
	if (info == nullptr)
		return false;
	std::vector<Mapping> maps;
	if (!ParseSelfMaps(maps)) {
		*error = "cannot read /proc/self/maps";
		return false;
	}
	const Mapping *mapping = FindMapping(maps, info);
	if (mapping == nullptr || !IsPropertyAreaFile(mapping->path) || mapping->offset != 0) {
		*error = "cannot locate the property area backing \"" + name + "\"";
		return false;
	}
	uintptr_t infoAddress = reinterpret_cast<uintptr_t>(info);
	if (infoAddress < mapping->start + kPropertyAreaHeaderSize) {
		*error = "property area mapping is inconsistent";
		return false;
	}
	uint32_t dataOffset =
		static_cast<uint32_t>(infoAddress - mapping->start - kPropertyAreaHeaderSize);
	WritableMapping area;
	if (!area.Open(mapping->path, error) ||
	    !ValidatePropertyArea(area.Data(), area.Size(), error)) {
		return false;
	}
	size_t dataSize = area.Size() - kPropertyAreaHeaderSize;

	// Find the trie node holding this prop_info and detach it.
	uint32_t current = 0;
	size_t remainingStart = 0;
	for (;;) {
		size_t dot = name.find('.', remainingStart);
		bool wantSubtree = dot != std::string::npos;
		size_t end = wantSubtree ? dot : name.size();
		if (end == remainingStart) {
			*error = "invalid property name";
			return false;
		}
		uint32_t children = LoadTriePointer(area.Data(), current, kTrieNodeChildrenOffset);
		if (children == 0) {
			*error = "property trie node not found";
			return false;
		}
		uint32_t node = 0;
		if (!FindTrieNode(area.Data(), dataSize, children, name.data() + remainingStart,
				  end - remainingStart, false, &node, error)) {
			return false;
		}
		current = node;
		if (!wantSubtree)
			break;
		remainingStart = dot + 1;
	}
	uint32_t propOffset = LoadTriePointer(area.Data(), current, kTrieNodePropOffset);
	if (propOffset != dataOffset) {
		*error = "property trie lookup mismatch";
		return false;
	}
	StoreTriePointer(area.Data(), current, kTrieNodePropOffset, 0);

	uint8_t *prop = area.Data() + kPropertyAreaHeaderSize + propOffset;
	uint32_t serial = LoadU32(prop);
	if ((serial & kLongFlag) != 0) {
		uint32_t relative = LoadU32(prop + kPropInfoLongOffsetOffset);
		size_t lvAbs = kPropertyAreaHeaderSize + propOffset + relative;
		if (lvAbs < area.Size()) {
			char *lv = reinterpret_cast<char *>(area.Data() + lvAbs);
			size_t lvLen = strnlen(lv, area.Size() - lvAbs);
			std::memset(lv, 0, lvLen);
		}
	}
	size_t nameAbs = kPropertyAreaHeaderSize + propOffset + kPropInfoHeaderSize;
	if (nameAbs < area.Size()) {
		char *np = reinterpret_cast<char *>(area.Data() + nameAbs);
		size_t nameLen = strnlen(np, area.Size() - nameAbs);
		std::memset(np, 0, nameLen);
	}
	std::memset(prop, 0, kPropInfoHeaderSize);

	WritableMapping serialArea;
	std::string ignored;
	if (serialArea.Open(SerialAreaPath(), &ignored) &&
	    ValidatePropertyArea(serialArea.Data(), serialArea.Size(), &ignored)) {
		BumpAreaSerial(reinterpret_cast<uint32_t *>(serialArea.Data() + 4));
	}
	return true;
}

// Rebuild one property area by copying its live properties into a fresh anon
// area and writing the compacted contents back.
bool RebuildAreaFile(const std::string &path, std::string *error)
{
	WritableMapping area;
	if (!area.Open(path, error) || !ValidatePropertyArea(area.Data(), area.Size(), error)) {
		return false;
	}
	struct Entry {
		std::string name;
		std::string value;
	};
	std::vector<Entry> entries;
	size_t dataSize = area.Size() - kPropertyAreaHeaderSize;
	bool failed = false;

	std::function<void(uint32_t, int)> collect = [&](uint32_t offset, int depth) {
		if (failed || depth > 256) {
			failed = true;
			return;
		}
		if (!CheckedRange(offset, kTrieNodeHeaderSize, dataSize)) {
			failed = true;
			return;
		}
		const uint8_t *node = area.Data() + kPropertyAreaHeaderSize + offset;
		uint32_t namelen = LoadU32(node);
		if (!CheckedRange(offset + kTrieNodeHeaderSize, namelen + 1, dataSize)) {
			failed = true;
			return;
		}
		uint32_t prop = LoadU32(node + kTrieNodePropOffset);
		uint32_t left = LoadU32(node + kTrieNodeLeftOffset);
		uint32_t right = LoadU32(node + kTrieNodeRightOffset);
		uint32_t children = LoadU32(node + kTrieNodeChildrenOffset);
		if (left != 0)
			collect(left, depth + 1);
		if (prop != 0) {
			if (!CheckedRange(prop, kPropInfoHeaderSize + 1, dataSize)) {
				failed = true;
				return;
			}
			const uint8_t *pi = area.Data() + kPropertyAreaHeaderSize + prop;
			const char *name = reinterpret_cast<const char *>(pi + kPropInfoHeaderSize);
			size_t name_len = strnlen(name, dataSize - prop - kPropInfoHeaderSize);
			uint32_t serial = LoadU32(pi);
			std::string value;
			if ((serial & kLongFlag) != 0) {
				uint32_t relative = LoadU32(pi + kPropInfoLongOffsetOffset);
				size_t lv_off = kPropertyAreaHeaderSize + prop + relative;
				if (lv_off >= area.Size()) {
					failed = true;
					return;
				}
				const char *lv =
					reinterpret_cast<const char *>(area.Data() + lv_off);
				value.assign(lv, strnlen(lv, area.Size() - lv_off));
			} else {
				size_t len = std::min<size_t>(serial >> 24, kValueMax);
				value.assign(
					reinterpret_cast<const char *>(pi + kPropInfoValueOffset),
					len);
			}
			entries.push_back(Entry{ std::string(name, name_len), std::move(value) });
		}
		if (children != 0)
			collect(children, depth + 1);
		if (right != 0)
			collect(right, depth + 1);
	};
	collect(0, 0);
	if (failed) {
		*error = "corrupted property area";
		return false;
	}

	size_t anonSize = area.Size();
	void *memory =
		mmap(nullptr, anonSize, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
	if (memory == MAP_FAILED) {
		*error = "cannot allocate temporary property area";
		return false;
	}
	auto *anon = static_cast<uint8_t *>(memory);
	StoreU32(anon, HasDirtyBackupArea(area.Data(), dataSize) ?
			       static_cast<uint32_t>(kTrieNodeHeaderSize + kValueMax) :
			       static_cast<uint32_t>(kTrieNodeHeaderSize));
	StoreU32(anon + 8, kPropertyAreaMagic);
	StoreU32(anon + 12, kPropertyAreaVersion);
	for (const auto &entry : entries) {
		std::string insert_error;
		if (!InsertPropInfo(anon, anonSize, entry.name, entry.value, nullptr, nullptr,
				    &insert_error)) {
			munmap(memory, anonSize);
			*error = "rebuild failed: " + insert_error;
			return false;
		}
	}
	uint32_t oldUsed = LoadU32(area.Data());
	uint32_t newUsed = LoadU32(anon);
	std::memcpy(area.Data() + kPropertyAreaHeaderSize, anon + kPropertyAreaHeaderSize, newUsed);
	if (oldUsed > newUsed) {
		std::memset(area.Data() + kPropertyAreaHeaderSize + newUsed, 0, oldUsed - newUsed);
	}
	StoreU32(area.Data(), newUsed);
	munmap(memory, anonSize);
	return true;
}

// ── CLI ──────────────────────────────────────────────────────────────────────

void Usage()
{
	std::fputs(
		"Magisk-compatible system property tool\n"
		"\n"
		"Usage: resetprop [OPTIONS] [ARGUMENTS]...\n"
		"\n"
		"Arguments:\n"
		"  NAME   Property name.\n"
		"  VALUE  Property value (for set or wait-for-value).\n"
		"\n"
		"Options:\n"
		"  -n, --skip-svc          Skip property_service (force direct mmap operation)\n"
		"  -p, --persistent        Also operate on persistent property storage (persist.* files)\n"
		"  -P                      Only read persistent properties from storage\n"
		"  -d, --delete            Delete the named property\n"
		"  -v, --verbose           Verbose output\n"
		"  -w, --wait              Wait for a property to exist or change from a given value to another value\n"
		"      --timeout <SECONDS> Timeout in seconds for --wait (default: wait forever)\n"
		"  -f, --file <FILE>       Load and set properties from FILE\n"
		"  -c, --rebuild           Rebuild a property area by SELinux context name, or all property areas if name is not given\n"
		"  -Z                      Show SELinux context when listing properties, or if -c is used, rebuild the property area containing the property NAME\n"
		"      --force             Force rebuild all property areas\n"
		"  -h, --help              Print help\n"
		"  -V, --version           Print version\n",
		stderr);
}

struct Options {
	bool skip_svc = false;
	bool persistent = false;
	bool persist_only = false;
	bool delete_mode = false;
	bool verbose = false;
	bool wait_mode = false;
	bool rebuild = false;
	bool show_context = false;
	bool force = false;
	bool help = false;
	bool version = false;
	std::optional<double> timeout;
	std::optional<std::string> file;
	std::vector<std::string> arguments;
};

bool ParseTimeout(const std::string &text, double *out)
{
	if (text.empty())
		return false;
	char *end = nullptr;
	errno = 0;
	double value = std::strtod(text.c_str(), &end);
	if (errno != 0 || end == nullptr || *end != '\0')
		return false;
	if (!std::isfinite(value) || value < 0)
		return false;
	*out = value;
	return true;
}

bool ParseOptions(const std::vector<std::string> &args, Options *opts, std::string *error)
{
	bool trailing = false;
	for (size_t i = 1; i < args.size(); ++i) {
		const std::string &arg = args[i];
		if (trailing) {
			opts->arguments.push_back(arg);
			continue;
		}
		if (arg == "--") {
			trailing = true;
			continue;
		}
		if (arg.empty() || arg[0] != '-') {
			opts->arguments.push_back(arg);
			trailing = true;
			continue;
		}
		if (StartsWith(arg, "--")) {
			std::string name = arg;
			std::optional<std::string> attached;
			size_t eq = arg.find('=');
			if (eq != std::string::npos) {
				name = arg.substr(0, eq);
				attached = arg.substr(eq + 1);
			}
			if (name == "--skip-svc")
				opts->skip_svc = true;
			else if (name == "--persistent")
				opts->persistent = true;
			else if (name == "--delete")
				opts->delete_mode = true;
			else if (name == "--verbose")
				opts->verbose = true;
			else if (name == "--wait")
				opts->wait_mode = true;
			else if (name == "--rebuild" || name == "--compact")
				opts->rebuild = true;
			else if (name == "--force")
				opts->force = true;
			else if (name == "--help")
				opts->help = true;
			else if (name == "--version")
				opts->version = true;
			else if (name == "--timeout") {
				std::string value;
				if (attached) {
					value = *attached;
				} else if (i + 1 < args.size()) {
					value = args[++i];
				} else {
					*error = "missing value for --timeout";
					return false;
				}
				double timeout = 0;
				if (!ParseTimeout(value, &timeout)) {
					*error = "invalid value '" + value + "' for '--timeout'";
					return false;
				}
				opts->timeout = timeout;
			} else if (name == "--file") {
				std::string value;
				if (attached) {
					value = *attached;
				} else if (i + 1 < args.size()) {
					value = args[++i];
				} else {
					*error = "missing value for --file";
					return false;
				}
				opts->file = value;
			} else {
				*error = "unexpected argument '" + arg + "' found";
				return false;
			}
			continue;
		}
		for (size_t j = 1; j < arg.size(); ++j) {
			char c = arg[j];
			if (c == 'n')
				opts->skip_svc = true;
			else if (c == 'p')
				opts->persistent = true;
			else if (c == 'P')
				opts->persist_only = true;
			else if (c == 'd')
				opts->delete_mode = true;
			else if (c == 'v')
				opts->verbose = true;
			else if (c == 'w')
				opts->wait_mode = true;
			else if (c == 'Z')
				opts->show_context = true;
			else if (c == 'c')
				opts->rebuild = true;
			else if (c == 'h')
				opts->help = true;
			else if (c == 'V')
				opts->version = true;
			else if (c == 'f') {
				std::string value;
				if (j + 1 < arg.size()) {
					value = arg.substr(j + 1);
				} else if (i + 1 < args.size()) {
					value = args[++i];
				} else {
					*error = "missing value for -f";
					return false;
				}
				opts->file = value;
				break;
			} else {
				*error = "unexpected argument '" + arg + "' found";
				return false;
			}
		}
	}
	if (opts->arguments.size() > 2) {
		*error = "unexpected argument '" + opts->arguments[2] + "' found";
		return false;
	}
	return true;
}

int PrintError(const std::string &message)
{
	std::fprintf(stderr, "resetprop: %s\n", message.c_str());
	return 1;
}

int Run(const std::vector<std::string> &args)
{
	Options opts;
	std::string error;
	if (!ParseOptions(args, &opts, &error)) {
		std::fprintf(stderr, "resetprop: %s\n", error.c_str());
		Usage();
		return 1;
	}
	if (opts.help) {
		Usage();
		return 0;
	}
	if (opts.version) {
		std::printf("resetprop %s\n", NKSU_VERSION);
		return 0;
	}

	PropertyContexts contexts;
	contexts.Load();
	auto context_for = [&](const std::string &name) { return contexts.ContextForName(name); };

	const int special_modes = (opts.wait_mode ? 1 : 0) + (opts.delete_mode ? 1 : 0) +
				  (opts.file.has_value() ? 1 : 0);
	if (special_modes > 1)
		return PrintError("multiple operation modes detected");
	if (opts.rebuild && !(special_modes == 0 || opts.delete_mode)) {
		return PrintError("Only -d can be used with -c");
	}

	const std::optional<std::string> name =
		opts.arguments.empty() ? std::nullopt :
					 std::optional<std::string>(opts.arguments[0]);
	const std::optional<std::string> value =
		opts.arguments.size() >= 2 ? std::optional<std::string>(opts.arguments[1]) :
					     std::nullopt;

	auto set_one = [&](const std::string &key, const std::string &val, bool *need_rebuild,
			   std::string *err) -> bool {
		bool rebuild = false;
		if (!SetProperty(key, val, opts.skip_svc, &rebuild, err))
			return false;
		bool skip = opts.skip_svc || StartsWith(key, "ro.");
		if (skip && opts.persistent && StartsWith(key, "persist.")) {
			if (!WritePersistentProperty(key, val)) {
				*err = "failed to write persistent property " + key;
				return false;
			}
		}
		if (opts.verbose) {
			std::fprintf(stderr, "resetprop: set %s=%s\n", key.c_str(), val.c_str());
		}
		if (need_rebuild != nullptr)
			*need_rebuild = rebuild;
		return true;
	};

	if (opts.wait_mode) {
		if (!name)
			return PrintError("--wait requires a property name");
		std::optional<std::chrono::steady_clock::time_point> deadline;
		if (opts.timeout) {
			deadline = std::chrono::steady_clock::now() +
				   std::chrono::duration_cast<std::chrono::steady_clock::duration>(
					   std::chrono::duration<double>(*opts.timeout));
		}
		for (;;) {
			std::string current;
			if (ReadPropertyValue(*name, &current)) {
				if (!value || current != *value)
					return 0;
			}
			if (deadline && std::chrono::steady_clock::now() >= *deadline) {
				std::fprintf(stderr, "resetprop: timeout waiting for %s\n",
					     name->c_str());
				return 2;
			}
			usleep(20000);
		}
	}

	if (opts.file) {
		std::ifstream input(*opts.file);
		if (!input) {
			return PrintError("Failed to open " + *opts.file + ": " +
					  std::strerror(errno));
		}
		bool need_rebuild = false;
		std::string line;
		while (std::getline(input, line)) {
			line = Trim(line);
			if (line.empty() || line[0] == '#')
				continue;
			size_t eq = line.find('=');
			if (eq == std::string::npos)
				continue;
			std::string key = Trim(line.substr(0, eq));
			std::string val = Trim(line.substr(eq + 1));
			if (key.empty())
				continue;
			bool prop_rebuild = false;
			if (!set_one(key, val, &prop_rebuild, &error)) {
				return PrintError("Failed to load properties from file: " + error);
			}
			need_rebuild = need_rebuild || prop_rebuild;
		}
		if (need_rebuild) {
			std::fprintf(stderr, "resetprop: warning: rebuild is needed!\n");
		}
		return 0;
	}

	if (opts.delete_mode) {
		if (!name)
			return PrintError("--delete requires a property name");
		if (!DeleteProperty(*name, &error)) {
			if (!error.empty())
				return PrintError("delete failed: " + error);
			return PrintError(*name + " not found");
		}
		if (opts.persistent && StartsWith(*name, "persist.")) {
			if (!DeletePersistentProperty(*name)) {
				return PrintError("failed to delete persistent property " + *name);
			}
		}
		if (opts.verbose) {
			std::fprintf(stderr, "resetprop: deleted %s\n", name->c_str());
		}
		if (!opts.rebuild)
			return 0;
	}

	if (opts.rebuild) {
		if (name) {
			std::string context = (opts.show_context || opts.delete_mode) ?
						      context_for(*name) :
						      *name;
			std::string path = contexts.PathForContext(context);
			if (!RebuildAreaFile(path, &error))
				return PrintError(error);
			return 0;
		}
		bool all_success = true;
		for (const auto &context : contexts.ListContexts()) {
			std::string rebuild_error;
			if (!RebuildAreaFile(contexts.PathForContext(context), &rebuild_error)) {
				std::fprintf(stderr, "resetprop: failed to rebuild area %s: %s\n",
					     context.c_str(), rebuild_error.c_str());
				all_success = false;
			}
		}
		if (!all_success) {
			std::fprintf(stderr, "Something wrong happened, see log for detail.\n");
			return 1;
		}
		return 0;
	}

	if (name && value) {
		bool need_rebuild = false;
		if (!set_one(*name, *value, &need_rebuild, &error)) {
			return PrintError("Failed to set " + *name + ": " + error);
		}
		if (need_rebuild) {
			std::fprintf(stderr, "resetprop: warning: rebuild is needed!\n");
		}
		return 0;
	}

	if (name) {
		if (opts.show_context) {
			std::printf("%s\n", context_for(*name).c_str());
			return 0;
		}
		if (!opts.persist_only) {
			std::string current;
			if (ReadPropertyValue(*name, &current)) {
				std::printf("%s\n", current.c_str());
				return 0;
			}
		}
		if ((opts.persistent || opts.persist_only) && StartsWith(*name, "persist.")) {
			for (const auto &prop : LoadPersistentProperties()) {
				if (prop.name == *name) {
					std::printf("%s\n", prop.value.c_str());
					return 0;
				}
			}
		}
		return PrintError(*name + " not found");
	}

	if (value)
		return PrintError("property name is required");

	if (!opts.persist_only) {
		ShowAllProperties(opts.show_context, context_for);
	}
	if (opts.persistent || opts.persist_only) {
		auto props = LoadPersistentProperties();
		if (!opts.persist_only) {
			// Merge persistent properties that are not present in the system list.
			std::vector<std::pair<std::string, std::string>> extra;
			for (const auto &prop : props) {
				std::string ignored;
				if (!ReadPropertyValue(prop.name, &ignored)) {
					extra.emplace_back(prop.name, prop.value);
				}
			}
			std::sort(extra.begin(), extra.end());
			for (const auto &[prop_name, prop_value] : extra) {
				std::printf("[%s]: [%s]\n", prop_name.c_str(), prop_value.c_str());
			}
		} else {
			for (const auto &prop : props) {
				if (opts.show_context) {
					std::printf("[%s]: [%s]\n", prop.name.c_str(),
						    context_for(prop.name).c_str());
				} else {
					std::printf("[%s]: [%s]\n", prop.name.c_str(),
						    prop.value.c_str());
				}
			}
		}
	}
	return 0;
}

} // namespace

int main(int argc, char **argv)
{
	std::vector<std::string> args;
	args.reserve(static_cast<size_t>(argc));
	for (int i = 0; i < argc; ++i) {
		args.emplace_back(argv[i] ? argv[i] : "");
	}
	return Run(args);
}
