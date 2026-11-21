package org.shppointcap.app

import android.content.Context
import org.gcap.core.ShpFormat
import java.io.File

object FixtureBuilder {

    fun provision(context: Context) {
        val dir = File(context.cacheDir, "no-folder-picked")
        if (dir.exists()) dir.deleteRecursively()
        dir.mkdirs()

        val coords = listOf(
            doubleArrayOf(500000.0, 5600000.0),
            doubleArrayOf(500010.0, 5600010.0),
        )
        dir.resolve("xgv_mp.shp").writeBytes(ShpFormat.buildPointShp(coords))
        dir.resolve("xgv_mp.shx").writeBytes(ShpFormat.buildPointShx(coords))
        dir.resolve("xgv_mp.dbf").writeBytes(
            ShpFormat.buildDbf(ByteArray(0), listOf("PT001", "PT002"), "Name", 15)
        )
        val prj = ("PROJCS[\"NAD_1983_UTM_Zone_10N\",GEOGCS[\"GCS_North_American_1983\"," +
            "DATUM[\"D_North_American_1983\",SPHEROID[\"GRS_1980\",6378137.0,298.257222101]]," +
            "PRIMEM[\"Greenwich\",0.0],UNIT[\"Degree\",0.0174532925199433]]," +
            "PROJECTION[\"Transverse_Mercator\"],PARAMETER[\"False_Easting\",500000.0]," +
            "PARAMETER[\"False_Northing\",0.0],PARAMETER[\"Central_Meridian\",-123.0]," +
            "PARAMETER[\"Scale_Factor\",0.9996],PARAMETER[\"Latitude_Of_Origin\",0.0]," +
            "UNIT[\"Meter\",1.0]]\n")
        dir.resolve("xgv_mp.prj").writeText(prj)
        dir.resolve("xgv_mp.cpg").writeText("UTF-8\n")

        // Empty POINTS layer so MOB can append.
        val empty = emptyList<DoubleArray>()
        dir.resolve("points.shp").writeBytes(ShpFormat.buildPointShp(empty))
        dir.resolve("points.shx").writeBytes(ShpFormat.buildPointShx(empty))
        dir.resolve("points.dbf").writeBytes(
            ShpFormat.buildDbf(ByteArray(0), emptyList(), "Name", 15)
        )
    }

    // ---------- reflection helpers (test-only) ----------

    fun invokeNoArg(activity: Any, name: String) {
        val m = activity::class.java.getDeclaredMethod(name)
        m.isAccessible = true
        m.invoke(activity)
    }

    fun getBoolean(activity: Any, name: String): Boolean {
        val f = activity::class.java.getDeclaredField(name)
        f.isAccessible = true
        return f.getBoolean(activity)
    }

    fun getField(activity: Any, name: String): Any? {
        val f = activity::class.java.getDeclaredField(name)
        f.isAccessible = true
        return f.get(activity)
    }

    fun setField(activity: Any, name: String, value: Any?) {
        val f = activity::class.java.getDeclaredField(name)
        f.isAccessible = true
        f.set(activity, value)
    }

    fun addPoint(activity: Any, e: Double, n: Double, name: String) {
        val field = activity::class.java.getDeclaredField("addedPoints")
        field.isAccessible = true
        val list = field.get(activity) as MutableList<Any>
        val editPointClass = activity::class.java.declaredClasses.first { it.simpleName == "EditPoint" }
        val ctor = editPointClass.getDeclaredConstructor(Double::class.javaPrimitiveType, Double::class.javaPrimitiveType, String::class.java)
        ctor.isAccessible = true
        val ep = ctor.newInstance(e, n, name)
        list.add(ep)
        val dirty = activity::class.java.getDeclaredField("dirty")
        dirty.isAccessible = true
        dirty.setBoolean(activity, true)
    }

    fun countShpRecords(file: File): Int {
        if (!file.exists()) return 0
        return try {
            org.gcap.core.ShpFormat.readShp(file.readBytes(), -1e18, -1e18, 1e18, 1e18).size
        } catch (e: Exception) { 0 }
    }
}
