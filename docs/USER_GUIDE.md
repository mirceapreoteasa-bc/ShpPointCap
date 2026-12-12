# Forest Point Collector: user guide

This guide explains how to set up the layers folder, create and check layers, and collect
points and tracks on the map. It was written from the app's screen labels and messages
(updated 11 December 2026). Check it on your phone and tell us what differs.

## 1. Install the app
There are two installers:
- `app-standard-debug.apk` for Android 8 and later (BV5200 Pro, Armor 30 Pro, Active 8 Pro and most
  other phones);
- `app-bv9800-debug.apk` for the BV9800 (Android 9).

Copy the APK to the phone and open it, allowing "Install unknown apps" for the app you open it with.

- If the phone says the app **cannot be updated** (it was installed from another computer's build),
  uninstall the old app first. Your layers and project file stay in the layers folder. After
  reinstalling, pick the layers folder again (step 2).
- The first few starts after installing are slower (about 2.4 s on the BV5200). Once the phone has
  been charging idle, usually overnight, Android optimises the app and it starts in about 1.3 s.

## 2. Set up the layers folder
The app reads its shapefiles from a folder on the phone's internal storage.

1. Open the app and go to **Settings**.
2. In the **Layers folder** row, tap **Change…** and choose a folder on internal storage.
   Pick a folder, not a single file.
3. The folder should contain a subfolder named **GPS_MAP**. If you see the message
   "is GPS_MAP present in the picked folder?", create that subfolder inside the folder you picked
   and try again.
4. Put your layers in that folder. Each layer is a set of files with the same name:
   `.shp`, `.shx`, `.dbf` and `.prj` (and `.cpg` if you have it).

Settings and Layer settings read every layer when they open. Meanwhile they show a box such as
"Reading the Layers folder…" or "Reading layer 11 of 21". It takes under a second with about
20 layers.

## 3. Add a basemap (optional)
A basemap is an offline map image drawn under your layers. The app reads two kinds:
- **GeoTIFF (`.tif`)**: it must be in the same UTM zone as your layers (for example UTM Zone 10N), and
  must have a `.prj` file with the same name next to it. The Lower Mainland basemap
  `lower_mainland_mtb_5m.tif` (164 MB) is one. The app reads only the part on screen, so a large file
  is fine. A file with built-in overviews (smaller copies of the image) is fast at every scale.
- **MBTiles (`.mbtiles`)**: it is copied into the app when you pick it.

To set it up:
1. Copy the `.tif` and its `.prj` into the layers folder.
2. In **Settings**, tick **Raster basemap enabled**.
3. In the **Raster basemap file** row, tap **Pick…** and choose the `.tif` (or `.mbtiles`).
   The phone's file picker may take a few seconds to list a large `.tif`.
4. Save the settings and tap **Start_MAP**. A message such as "Basemap lower_mainland_mtb_5m.tif
   (6 overviews)" confirms it opened.

When you zoom or pan, the basemap first shows the previous picture moved or stretched. The sharp
picture replaces it about a second after the map stops moving.

Messages you may see:
- **"GeoTIFF basemap … could not be opened: put it in the layers folder or pick it again in
  Settings"**: the file is not where it was picked. If a file with the same name is in the layers
  folder, the app uses that one by itself.
- **"GeoTIFF basemap skipped: it must be in the working UTM zone"**: the `.tif` is in another
  projection or zone, or its `.prj` is missing.
- **"The basemap could not be drawn here … Zoom in, or switch the basemap off in Settings."**: the
  phone ran out of memory for this view.

## 4. Create a new empty layer
1. In **Settings**, tap **Create…** in the **Create new layer** row.
2. Enter a **Layer name** and choose the **Coordinate system** (for example UTM Zone 10N).
3. Fill in the attribute fields: **Field 1** and **Field 2** (text, up to 15 characters).
4. Save. The app writes the `.shp`, `.shx`, `.dbf`, `.prj` and `.cpg` files into the layers folder.

## 5. Check the layers
In **Settings** there are three checks. None of them changes anything until you confirm a fix.
- **Verify layers → Verify…** checks that each `.shp` has its sidecar files (`.shx`, `.dbf`, `.prj`)
  and a readable header, and reports per layer.
- **Verify data → Verify…** reads every layer, one at a time, and reports its coordinate system,
  UTM zone and record count, any coordinate-system conflicts with the working zone, and any problems
  in its data. A warning such as "Missing required field 'Name'" is about the data, not a fault in the app.
- **Heal layers → Heal…** looks for problems it knows how to fix ("Checking layer 3 of 21") and lists
  them. Each fix is applied only after you tap **Fix** in the **Confirm fix** box. If nothing needs
  fixing it says "No issues found". Stop editing before you use it.
  - A missing `.cpg` gets one (UTF-8).
  - A missing `.prj` gets one saying UTM Zone 10N (NAD83), which is how the map already draws a layer
    with no `.prj`. The question says so first: if the layer is really in another zone, do not tap
    **Fix**; copy the right `.prj` in instead.
  - A fix only ever creates the one missing file. An existing `.prj` or `.cpg` is never replaced.

Each check shows a box such as "Checking layer 11 of 21" while it works.

## 6. Use the layers on the map
### The main page
The buttons, four across:

| | | | |
|---|---|---|---|
| **Start_MAP** | **Layer settings** | **Select feature** | **Start Editing** |
| **Close_MAP** | **Add layer** | **Unselect feature** | **Stop Editing** |
| **Settings** | **Remove layer** | **Add_Point** | **Editable layer** |
| **EXIT** | **Go to…** | **Delete_Point** | **Undo last edit** |
| **Pan** | **Record track** | **Stop recording track** | **Save Edits** |
| **Center at your location** | **Zoom_IN** | **Zoom_OUT** | **MOB** |

### Start the map
1. Tap **Start_MAP**. The map loads the layers from the folder.
2. If you changed the layers folder, tap **Close_MAP**, then **Start_MAP** again. The app
   asks you to do this after a change.

### Layers on the map
- **Layer settings** turns layers on or off and changes their style.
- **Add layer** copies one or more picked layers (the `.shp` and the files that go with it) into the
  layers folder, so they stay there and show in Layer settings like the others.
- **Remove layer** hides a layer from this map. Its files are kept, and Layer settings shows it as OFF.

### Editing points
1. Tap **Editable layer** and choose the point layer to edit (stop editing first if you are already
   editing).
2. Tap **Start Editing**.
3. **Add_Point**: the app asks where the point goes (see "Adding a point" below).
4. To delete a point: **Select feature**, tap the point ("Selected"), then **Delete_Point**. Only points
   of the layer being edited can be deleted. **Unselect feature** clears the selection.
5. **Undo last edit** takes back the last change ("Last edit undone").
6. **Save Edits** writes the edits to the layer. They are also saved automatically every 40 seconds
   (Settings → Save Edits every … seconds).
7. **Stop Editing** asks whether to save the last edits, discard them, or cancel.

### Adding a point: at the GPS location or by tapping
After **Add_Point** the app asks where the point goes:
- **At GPS location (average of N readings):** stand on the point. A box counts the readings
  ("Readings: 12 of 30"), with the last accuracy, the spread of the readings so far, and how many were
  not used. Only satellite fixes within the GPS accuracy threshold count; network positions are
  never used. When N readings are in, the point is placed at their average and the usual name box
  opens. **Use now** stops early and uses the readings so far; **Cancel** drops the point. The screen
  stays on while collecting. If no satellite reading comes for 10 seconds, the box says "No
  satellite reading for … s: the GPS has lost the signal here": move into the open, or Use now.
  This works in Pan mode too.
- **Tap the screen to location:** tap the map where the point goes, then name it as before. Turn
  panning off first: if the map is in Pan mode, tap **Center at your location**.

N is set in Settings: **GPS point collected uses at least … GPS readings** (default 30, 1 to 3600;
at one reading a second, 30 readings take about half a minute).

### Finding a point
**Go to…** lists the points of the Go to layer (by default `Ground_Call.shp`, labelled by its
`Call_Num` column) and takes the map to the one you pick. The layer and column are set in Settings.

### MOB
**MOB** saves a point with the current GPS position into `POINTS.shp` ("MOB saved: …").
Start_MAP must have been run first, and the app says "No GPS fix yet" until it has a position.
MOB refuses an old position (see "The GPS fix readout" below).

### The GPS fix readout
Under **Precision**, **GPS fix** shows how old the last position is: "now", "5 s ago", or
**"STALE 21 s ago"** when the signal has been lost for 10 seconds or more. With a stale fix, MOB and
Record track refuse ("GPS fix is 34 s ago (signal lost?)"), and a running track skips the old
positions instead of recording a point where you no longer are.

### Recording a track
1. Tap **Record track** once the GPS has a position. The app confirms "Recording track → track", and a
   **"Recording track"** notification appears; it keeps the app running while the phone is locked or
   another app is open. On Android 13 and later the app asks once to show notifications: allow it.
2. Points are added at the interval set in Settings (**Record track interval … seconds** and
   **Minimum distance … meters in track**). A sudden jump far from the last point is left out.
3. Every point is written at once to a safety file on the phone, so the track is not lost if the app
   is closed, crashes, or the phone kills it.
4. Tap **Stop recording track** to save it into the track layer (default `track.shp`) plus a `.gpx`
   file. A track with only one point is not saved.
5. **EXIT while recording** asks **"Save track?"**: **Save and exit**, **Discard** (asks again,
   because the points are then deleted for good) or **Cancel**.
6. **A track that was never saved** (after a crash, a kill or a flat battery) is offered at the next
   **Start_MAP**: "Unsaved track … was never saved. Save it now?" with **Save it**, **Discard** or
   **Later**. Record track will not start a new track over it. The safety file is deleted only after
   the track is written, so if saving fails it is offered again.

### Zooming, panning and following the GPS
- **Zoom_IN / Zoom_OUT** step through the scales listed in Settings (**Available scales for zoom
  functions**). The map first shows the layers enlarged or shrunk, slightly blurred, and redraws them
  sharp a moment later. North always stays up.
- **Pan:** turns on Pan mode ("Pan on - drag the map"). The layers move with your finger and are redrawn
  sharp a quarter of a second after you stop.
- **Two fingers, in any mode:** spread or pinch to zoom about your fingers (within the Settings zoom
  limits); move both fingers to pan, north stays up. Lifting the fingers never adds a point.
  While the map follows the GPS, a pinch zooms about the centre. Once you move the map with two
  fingers it stops following (Add_Point and Select still work) until you tap **Center at your
  location**.
- **Center at your location** puts the map back on your position and turns Pan mode off.
- **Following the GPS:** the map re-centres on your position only once you have moved about 4 % of the
  screen width from the centre (about 20 m at 1:10 000). The red cross follows you on every fix, also
  while the map is panned or moved away.
- **The layer you are editing** is always drawn at once, so a new point appears straight away.

## 7. Moving to another phone
You can copy the whole layers folder (layers, project `.json` file, basemap and its `.prj`) from one
phone to another, including between Android versions. The project file holds no phone-specific
settings.

On the new phone:
1. Install the app.
2. In **Settings**, pick the copied folder as the **Layers folder**. Folder permission belongs to each
   phone and each installation, so it has to be given again.
3. Tap **Start_MAP**. The basemap is found by its file name in the layers folder, with no need to pick
   it again.

## 8. Settings that matter
- **Default Coordinate System:** Auto (first layer), UTM Zone, or WGS84 (auto zone).
- **Save Edits every … seconds:** autosave interval (blank = no autosave). Default 40.
- **Add Point layer:** default target for Add_Point (default `XGV_MP.shp`).
- **MOB point collection layer:** fixed to `POINTS.shp`.
- **Track line collection layer:** target for recorded tracks (default `track.shp`).
- **Record track interval … seconds / Minimum distance … meters in track:** how often a track point
  is added.
- **GPS accuracy threshold (metres):** a MOB or track point is not recorded when the GPS is less accurate than this ("GPS accuracy … exceeds threshold … - not recorded").
- **Available scales for zoom functions / Default Scale:** the scales Zoom_IN and Zoom_OUT step
  through, and the scale the map opens at.
- **Default layer for "Go to …" / Search value in .dbf "Go to…" layer:** the layer and column
  Go to… lists (default `Ground_Call.shp`, `Call_Num`).
- **Save Map Settings / Save Map As:** saves the settings into a named map file. Default name is "mirshp".
- **Raster basemap enabled / Raster basemap file:** see section 3.
- **Restore default settings:** resets the settings to the shipped defaults and keeps the layer list.
- **GPS point collected uses at least … GPS readings:** how many readings Add_Point "At GPS location"
  averages (section 6).

## 9. GPS signal check
Settings → **GPS signal** → **Check…** opens a live box (it listens only while open):
- A **sky plot**, north up: one dot per satellite, coloured by system, filled when used in the fix,
  larger when stronger. The rings are 30° and 60° above the horizon.
- **Precision to expect:** the phone's own ± accuracy (about 2 in 3 fixes fall within it, 19 in 20
  within twice that), and a rule-of-thumb range from the satellites used and their strength, with
  the reasons (few high satellites, many low ones, faint signals, dual frequency L5/E5a in use).
- **Satellites** used / seen per system: GPS (USA), GLONASS (Russia), Galileo (EU), BeiDou (China),
  QZSS (Japan), SBAS, NavIC (India); counts by height above the horizon; time to first fix; the 12
  strongest satellites.

Use it before collecting points: under canopy or indoors expect faint signals (under 25 dB-Hz) and a
larger error; averaging more readings helps.

## 10. Point layer report
Settings → **Point layer report** → **Report…** writes a text report for the point layers the app
collects into: the **Add Point layer** (for example `xgv_mp.shp`) and the MOB layer (`POINTS.shp`).
For each layer it writes `<layer>_report.txt` into the layers folder (for example
`xgv_mp_report.txt`) and shows it on screen. The report lists the coordinate system, the naming
field, and every point by name with X, Y, Z and UTM zone; for a WGS 84 layer it adds the UTM
easting and northing. Deleted records are left out and counted in a note at the end. Running
it again replaces the old report.
