#include <filesystem>
#include <fstream>
#include <iterator>
#include <string>

namespace fs = std::filesystem;

namespace
{
std::string read_proc_file(const char *path)
{
	std::ifstream in(path, std::ios::binary);

	if (!in)
		return {};
	return std::string(std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>());
}

bool is_charger_mode(const std::string &cmdline, const std::string &bootconfig)
{
	return bootconfig.find("androidboot.mode = \"charger\"") != std::string::npos ||
	       cmdline.find("androidboot.mode=charger") != std::string::npos;
}

bool force_normal_boot(const std::string &cmdline, const std::string &bootconfig)
{
	return bootconfig.find("androidboot.force_normal_boot = \"1\"") != std::string::npos ||
	       cmdline.find("androidboot.force_normal_boot=1") != std::string::npos;
}
} // namespace

bool IsRecoveryMode()
{
	if (!fs::exists("/system/bin/recovery"))
		return false;

	const std::string cmdline = read_proc_file("/proc/cmdline");
	const std::string bootconfig = read_proc_file("/proc/bootconfig");
	if (is_charger_mode(cmdline, bootconfig))
		return false;
	return !force_normal_boot(cmdline, bootconfig);
}
