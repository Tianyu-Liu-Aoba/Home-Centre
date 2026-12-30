# Building a Home Centre tile

Open **Control centre → Plugin marketplace**. Choose **Create plugin** to edit a sample on the tablet, or **Import file** to load [reading-goals.json](reading-goals.json) from Android’s file picker. Review the tile, try the counter, choose **Add to dashboard** and tap **Install**. The tile appears after the existing cards. Long-press any card to move, resize, hide or pin it.

**Discover** contains five offline starters. **Installed** lets you edit, export, hide or uninstall tiles. To share a plugin, export the JSON and give that file to another user. Export includes the plugin definition, with any URLs you wrote in it. It excludes counter values, checklist progress and inventory data.

## Make it your own

Copy the example, replace the ID with a name you control, edit the labels and add blocks. Each file describes one native Compose tile. Home Centre supplies typography, wallpaper colours and scrolling. No build step or root access is needed.

Use one UTF-8 JSON object up to 32 KiB. All fields are required. Values in text fields must be printable and fit on one line.

| Field | Format |
| --- | --- |
| `api` | Integer 1 |
| `id` | Up to 72 characters. Use two or more dot-separated parts beginning with a lowercase letter. Each part may also include digits, underscores and hyphens. |
| `name` | Up to 36 characters |
| `author` | Up to 60 characters |
| `version` | Integer from 1 to 999999 |
| `description` | Up to 200 characters |
| `blocks` | Array of 1 to 12 objects, shown in order |

### Blocks

```json
[
  {"type":"text","text":"Morning routine"},
  {"type":"clock","label":"Local office","zone":"Europe/London"},
  {"type":"check","key":"bag","label":"Pack bag"},
  {"type":"counter","key":"laps","label":"Laps completed","max":20},
  {"type":"open","label":"Kitchen timer","target":"timer"},
  {"type":"link","label":"Read the forecast","url":"https://www.metoffice.gov.uk/"}
]
```

Replace the example’s `blocks` array with any combination above. Use a different key for each check or counter. Keys must start with a lowercase letter and use up to 32 lowercase letters, digits or underscores. Label length is limited to 56, text to 240 and zone to 64. Clocks follow the tablet’s time zone database. Counters start at zero and accept maximums from 1 to 9999.

An `open` block takes one of `timer`, `agent`, `saved`, `devices`, `calendar` and `music`. A `link` opens a user-tapped HTTPS URL up to 1024 characters in the Android handler. Keep credentials and private tokens out of URLs. The review panel shows the destinations. Preview interactions are temporary and navigation is disabled there.

### Stock management

For a dedicated inventory tile, use `"blocks": [{"type":"stock"}]` as in [Household stock](../app/src/main/assets/plugins/homecentre.stock.json). This block occupies the entire tile. Only the user can enter items and choose thresholds. The preview uses temporary example quantities. A second plugin ID creates an independent inventory, for example one for the utility room.

Keeping the ID and the stock block preserves the inventory on update. Switching away from this block deletes the list and clears its notifications. Hiding the tile keeps both. The host handles notifications locally.

## Updates and trust

Keep the ID and increase the version to update. State follows each block’s type and key, including after reordering. Reducing a counter limit clamps its saved value. Removing a key or changing its type discards its old value. To create an independent copy, change the ID. Hiding a tile preserves its state. Uninstalling removes its layout entry and values for the current profile.

Profiles share the tablet login. Each can install up to 24 plugins. Author and ID are self-declared. Check the source and the update destination before approving an import. This is a local, file-based catalogue. Version 1 supports the seven blocks above, without arbitrary scripts, native libraries, background jobs or access to other tiles’ data.

Further examples are in [the starter catalogue](../app/src/main/assets/plugins/).
