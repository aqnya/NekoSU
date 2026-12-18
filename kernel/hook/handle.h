/* SPDX-License-Identifier: GPL-3.0-or-later */
#ifndef HANDLE_H
#define HANDLE_H

#include <fmac.h>

struct task_struct;

long handle_prctl_hooks(struct pt_regs *regs);
long hook__NR_setresuid(struct pt_regs *regs);

/* Stage the su redirect page and hook the syscalls that redirect through it. */
int nksu_path_init(void);
void nksu_path_exit(void);

/* Steady-state hooks: the sys_enter / sched_process_fork tracepoints. */
int load_tracepoint_hook(void);
void unload_tracepoint_hook(void);

#endif /* HANDLE_H */
