// SPDX-License-Identifier: GPL-3.0-or-later
//! System integration: resetprop, properties and OS helpers.
//! The `su` executable is implemented separately in C++ under `manager/app/src/main/cpp/su`.

pub mod resetprop;
pub mod utils;

// su is intentionally a separate executable; its implementation is C++
// under manager/app/src/main/cpp/su.
