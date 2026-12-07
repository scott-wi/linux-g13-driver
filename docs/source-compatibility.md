# Retained Logitech source and remaining compatibility work

`source-profile.xml` preserves the selected profile, including source that has
no Linux interpretation yet. It is inert reference data, written in the same
staging directory as imported commands and banks before atomic publication.
Profile copying includes it; profile deletion removes it. Legacy callers that
provide a conversion without source continue to work and create no fabricated
reference. No source export is bundled in a release or committed as test data.
Tests use synthetic profiles and confirm script text, unknown attributes/settings,
active and backup records, intentional empty references, independent copying and
unchanged effective mappings.

## Lua (#15)

The current supported execution subset is empty. Scripts are never evaluated,
including top-level statements, import previews, profile activation and copying.
Import warnings explain where source is retained and that it is not executed.
Native keys, chords, sequences, text, layout switches and repeat modes remain the
available replacement tools in the command editor.

Public author-provided G13 exports demonstrate both an empty/comment-only
`OnEvent` handler ([Default Profile](https://github.com/cheshire137/logitech-g13-profiles/blob/main/Default%20Profile.xml))
and an event logger using `OutputLogMessage`
([Banished](https://github.com/cheshire137/logitech-g13-profiles/blob/main/Banished.xml)).
These are source-format examples, not proof that input-generating scripts are
compatible. Logging an event and generating held input require different
lifecycle contracts. Broader script inventory, a supported API model, explicit
enablement and bounded execution/translation are still required before execution
can be offered. A runtime dependency would require prior user approval.

Initial API/behavior inventory (all remain unexecuted):

| Author-provided source | Observed behavior | Compatibility work |
| --- | --- | --- |
| Default Profile export above | `OnEvent` with a commented-out logger | Recognize inert handlers without enabling arbitrary source |
| Banished export above | `OnEvent` and formatted `OutputLogMessage` | Bounded diagnostics and event arguments |
| [forivall's F13–F18 script](https://gist.github.com/forivall/3e223b27ff19c2fe4009) | Lua table lookup, `GetMKeyState`, `G_PRESSED`/`G_RELEASED`, `PressKey`/`ReleaseKey` | Held-key ownership and unconditional native cleanup on bank changes; the source's release branch itself is bank-conditional |

The last example is a standalone G-key script rather than a G13 XML fixture.
It informs runtime design but does not establish G13-specific event numbering or
Windows export encoding. No third-party script body is copied into fixtures.

Any future model must define G13 press/release events, M-bank events and profile
activation/deactivation; cancel work on profile/bank changes, disconnect and
shutdown; and release every script-generated held key. It must reject unsupported
APIs/semantics rather than partly execute a script. File/process/network APIs,
unbounded loops and silently invented Windows behavior are not implemented.

## Defaults and inheritance (#16)

The Banished export above has active and backup assignments for the same G13
control and only explicitly populated M1 assignments, while declaring backlight
colors for all three modes. That verifies the presence of those records in XML;
it does not establish what Windows emits for omitted controls in M2/M3. Source
flags such as `original` also do not by themselves establish inheritance.

Logitech's own [LGS guide](https://www.logitech.com/assets/51813/3/lgs-guide.pdf),
PDF page 81, distinguishes three UI operations: clearing an assignment, restoring
the profile/game's default, and restoring the device's generic action. These
are different user intents. The guide does not specify their XML encoding or
how omitted records resolve across banks; its examples span several device
families. It therefore supports preserving those distinctions for investigation,
not synthesizing one generic G13 mapping for every missing record.

The importer therefore activates only explicit non-backup records, adds the
documented physical M1–M3 layout-switch defaults and leaves other omissions
unassigned. Empty/missing macro references remain unsupported, without inventing
an intentional-unassignment versus inherited-default distinction. The fourth
Linux bank remains compatibility storage, not an additional Windows mode.

Completion requires controlled exports before/after assignment, explicit clearing,
bank changes and default restoration, paired with observed Windows/LGS behavior.
Record whether each state is omitted, an empty reference, a natural command,
backup or an explicit effective assignment. Only then implement proven effective
mappings and preview their provenance. Linux software tests cannot establish
these Windows semantics; device/layout validation remains outstanding too.
