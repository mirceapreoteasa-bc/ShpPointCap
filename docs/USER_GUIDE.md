# Forest Point Collector: user guide

This guide explains how to set up the layers folder and create point and line layers.
It was written from the app's screen labels and messages. Check it on your phone and
tell us what differs.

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
In **Settings**, tap **Verify…** in the **Verify layers** row. It checks that each `.shp` has its
sidecar files, a readable header, a known coordinate system, and matches the project.

## 6. Use the layers on the map
1. Go back to the main screen and tap **Start_MAP**. The map loads the layers from the folder.
2. If you changed the layers folder, tap **Close_MAP**, then **Start_MAP** again. The app
   asks you to do this after a change.
3. Choose the layer to edit in the **Editable layer** setting, then tap **Start Editing**.
   Tap the map to add a point, and **Save Edits** to write them to the layer.
4. **MOB** saves a point with the current GPS position into `POINTS.shp`.
   Start_MAP must have been run first, and the app says "No GPS fix yet" until it has a position.

### Zooming, panning and following the GPS
- **Zoom_IN / Zoom_OUT:** the map first shows the layers enlarged or shrunk, slightly blurred, and
  redraws them sharp a moment later.
- **Pan:** drag the map. The layers move with your finger and are redrawn sharp a quarter of a second
  after you stop.
- **Following the GPS:** the map re-centres on your position only once you have moved about 4 % of the
  screen width from the centre (about 20 m at 1:10 000). The red cross follows you on every fix.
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
- **Save Map Settings / Save Map As:** saves the settings into a named map file. Default name is "mirshp".
- **Raster basemap enabled / Raster basemap file:** see section 3.
- **Restore default settings:** resets the settings to the shipped defaults and keeps the layer list.
