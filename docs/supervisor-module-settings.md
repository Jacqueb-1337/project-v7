# Module settings in PV7 Supervisor

A selected module can declare a settings section in module.json. Add a string
to wrapperProperties at pv7.supervisor.settings.<module-id>. Its value is JSON
with version 1, a title, and an options array. The patcher embeds the schema
in the generated app, and Supervisor builds the controls. After this initial
Supervisor update, a new module option only needs a repatch, not a new patcher.

Each option has a unique key, label, type, default, and optional description.
Defaults and choice values are strings. Supported controls are choice (a
choices array of value/label objects), toggle ("true" or "false"), and
integer (with inclusive min and max).

The host activity also exposes
registerModuleSettings(String moduleId, String schemaJson) for runtime
registration. Call it before opening settings; the first valid
registration for a module wins. getModuleSetting(String moduleId, String key)
reads the saved value or declared default, or returns null for an unknown
option. Values stay in the generated app's private preferences. Module code
decides when to apply them.

ARMbat defaults to the current host display size in the game's orientation.
Supervisor also offers classic game dimensions, 720p, 1080p, and custom
dimensions. Changes apply on next launch.
