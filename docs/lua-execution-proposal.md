# Proposed bounded Lua model (not implemented)

Issue #15 needs an execution model before source can be enabled. The current
importer only retains source; this proposal adds no dependency and enables no
script. It is a concrete scope for dependency approval and implementation review.

## Runtime and enablement

Use Lua 5.4 embedded in the native driver, with its development library at build
time and shared runtime library at deployment. This requires explicit dependency
approval before changing CMake, installers, release metadata or distro recipes.
Candidate packages vary by distribution and must be verified in their actual
containers; do not assume one package spelling everywhere. No host installation
is part of approval for repository/container changes.

Each profile gets a separate VM and an explicit GUI **Enable supported Lua**
switch, off for every import and copy. Show source, supported API status and
errors before enabling. Only the retained profile's script text is eligible;
command source XML is never treated as code. Disabling or editing/replacing source
must cancel the old worker before any new instance starts. Profiles with script
errors keep their ordinary bindings and expose an unavailable/error state.

## Initial compatibility target

The [official LGS guide](https://www.logitech.com/assets/51813/3/lgs-guide.pdf),
PDF page 82, describes one script per profile and activation/deactivation with
that profile. This is lifecycle evidence; it does not establish compatibility
with the full Windows Lua API on Linux.

Start with `OnEvent(event, arg, family)`, G13 `G_PRESSED`/`G_RELEASED`, M-key
events and `PROFILE_ACTIVATED`/`PROFILE_DEACTIVATED`. Define `family="lhc"` for
the G13 and document the translation from printed G1–G22 and M1–M3 labels to
internal indices. Profile activation must occur after old output is released;
deactivation callbacks get only a bounded cleanup opportunity. Never run old
callbacks against a newly active profile.

The first output APIs would be `PressKey`, `ReleaseKey`, `PressAndReleaseKey`,
`Sleep`, `GetMKeyState` and bounded diagnostic logging. Key names must reuse a
verified mapping and reject unknown arguments. Bank queries return the actual
hardware bank; GUI editing-layout changes are not events. Programmatic bank
changes, mouse-position functions, LCD/backlight access, lock-key state, process
launching and other Windows-only APIs remain unsupported until separately defined.
Unsupported calls abort that callback and release its owned input; imports must
also report compatibility limitations without claiming static discovery is
complete for dynamically constructed Lua names.

## Execution and output ownership

Use one bounded FIFO worker per active device/profile generation, with no Lua VM
access from the USB or GTK thread. Apply a custom allocator with a fixed memory
ceiling, an instruction hook and monotonic callback deadline. Bound source size,
queue size, logging length/rate and requested sleeps. Queue overflow, allocation
failure and callback errors stop that generation and release owned input rather
than silently dropping a release event and continuing.

Expose only explicitly selected language/library functions. No `io`, `os`,
`package`, `debug`, module loader, file loader, dynamic chunk loader or native
extension access. Removing globals alone is not an execution bound: allocator,
instruction budget and deadline are required too. Cancellation must interrupt
Sleep and instruction execution; a callback never blocks the input thread.

Script output needs per-generation key ownership shared with ordinary binding
output, so cancellation cannot release a key still owned by another action.
Use the same balanced release mechanism for errors, disable, profile/bank change,
disconnect and shutdown. Worker destruction must join before its device state is
freed. A deactivation script cannot extend its lifetime by sleeping or looping.

## Required verification

Before enablement, add synthetic fixtures for event/bank order, supported and
unsupported calls, malformed source, top-level output, concurrent physical/script
key ownership, held input across profile changes, infinite loops, memory growth,
queue flooding, long Sleep and shutdown during a callback. Tests must use mocked
output, with no live G13 access. Distro builds and clean-runtime dependency checks
must pass after the new dependency is approved. Then verify the advertised subset
against representative author-provided exports and explicitly authorized hardware
tests. Existing inert imports must remain inert throughout rollout.
