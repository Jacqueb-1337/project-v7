# Shared wrapper template

Core 1.1.0 supplies the common wrapper APK as a catalog payload. Compatible patchers prefer it unless the backend declares its own template.

Adapters may call reportGuestObbAccess(String path, boolean success, String reason, boolean required) on the host activity, or declare pv7.backend.storagePollClass and pv7.backend.storagePollMethod for a static nullable String poll. Return tab-separated OBB filename, result (ok, missing, unreadable, corrupt), and required flag (1 or 0). Report actual guest access only. Optional probes must not request recovery. The supervisor owns card, pause, import and restart; adapters must observe access and implement pause.

Core 1.1.1 handles .pv7-directory.obb as a reserved event marker, never an import destination. When the filename is unknown, preserve the selected original main/patch OBB name after verifying its guest package.
