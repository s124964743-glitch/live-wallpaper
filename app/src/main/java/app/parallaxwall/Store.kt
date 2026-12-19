package app.parallaxwall

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Item(
    val id: String,
    val name: String,
    val kind: String, // "IMAGE" 或 "VIDEO"
    val ext: String,
    val fx: Float = 0.5f, // 構圖焦點（0..1），預設置中
    val fy: Float = 0.5f,
    val w: Int = 0,
    val h: Int = 0,
    val rot: Int = 0,     // 順時針旋轉角度：0 / 90 / 180 / 270
)

data class Settings(
    val parallax: Float = 0.6f,   // 整體視差強度
    val depth: Float = 0.7f,      // 立體深度（前後景位移差）
    val glow: Float = 0.5f,       // 光暈強度
    val pulse: Boolean = true,    // 光暈呼吸
    val light: Float = 0.4f,      // 光影掃過
    val dim: Float = 0f,          // 暗化
    val invertDepth: Boolean = false,
    val reverseDir: Boolean = false,
    val muteVideo: Boolean = true,
    val resumeVideo: Boolean = true, // 影片：true=接續播放，false=每次從頭播放
    val rotateMin: Int = 0,       // 輪播間隔（分鐘），0 = 關閉
    val clockOn: Boolean = true,  // 鎖定畫面時鐘
    val clockY: Float = 0.865f,   // 時鐘垂直位置（佔螢幕高度比例，預設在「指紋或上滑解鎖」上方）
    val clockSize: Float = 1.0f,
)

class Store(ctx: Context) {
    private val app = ctx.applicationContext
    private val sp: SharedPreferences = app.getSharedPreferences("wall", Context.MODE_PRIVATE)
    val dir: File = File(app.filesDir, "library").apply { mkdirs() }

    fun register(l: SharedPreferences.OnSharedPreferenceChangeListener) =
        sp.registerOnSharedPreferenceChangeListener(l)

    fun unregister(l: SharedPreferences.OnSharedPreferenceChangeListener) =
        sp.unregisterOnSharedPreferenceChangeListener(l)

    fun settings(): Settings {
        val d = Settings()
        return Settings(
            parallax = sp.getFloat("parallax", d.parallax),
            depth = sp.getFloat("depth", d.depth),
            glow = sp.getFloat("glow", d.glow),
            pulse = sp.getBoolean("pulse", d.pulse),
            light = sp.getFloat("light", d.light),
            dim = sp.getFloat("dim", d.dim),
            invertDepth = sp.getBoolean("invert", d.invertDepth),
            reverseDir = sp.getBoolean("reverse", d.reverseDir),
            muteVideo = sp.getBoolean("mute", d.muteVideo),
            resumeVideo = sp.getBoolean("resume", d.resumeVideo),
            rotateMin = sp.getInt("rotate", d.rotateMin),
            clockOn = sp.getBoolean("clockOn", d.clockOn),
            clockY = sp.getFloat("clockY", d.clockY),
            clockSize = sp.getFloat("clockSize", d.clockSize),
        )
    }

    fun save(s: Settings) {
        sp.edit()
            .putFloat("parallax", s.parallax)
            .putFloat("depth", s.depth)
            .putFloat("glow", s.glow)
            .putBoolean("pulse", s.pulse)
            .putFloat("light", s.light)
            .putFloat("dim", s.dim)
            .putBoolean("invert", s.invertDepth)
            .putBoolean("reverse", s.reverseDir)
            .putBoolean("mute", s.muteVideo)
            .putBoolean("resume", s.resumeVideo)
            .putInt("rotate", s.rotateMin)
            .putBoolean("clockOn", s.clockOn)
            .putFloat("clockY", s.clockY)
            .putFloat("clockSize", s.clockSize)
            .apply()
    }

    fun items(): List<Item> {
        val raw = sp.getString("items", "[]") ?: "[]"
        val arr = try {
            JSONArray(raw)
        } catch (e: Exception) {
            JSONArray()
        }
        val out = ArrayList<Item>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                Item(
                    id = o.optString("id"),
                    name = o.optString("name", "素材"),
                    kind = o.optString("kind", "IMAGE"),
                    ext = o.optString("ext", "jpg"),
                    fx = o.optDouble("fx", 0.5).toFloat(),
                    fy = o.optDouble("fy", 0.5).toFloat(),
                    w = o.optInt("w"),
                    h = o.optInt("h"),
                    rot = ((o.optInt("rot") % 360) + 360) % 360,
                )
            )
        }
        return out
    }

    private fun toJson(list: List<Item>): String {
        val arr = JSONArray()
        for (it in list) {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("kind", it.kind)
                    .put("ext", it.ext)
                    .put("fx", it.fx.toDouble())
                    .put("fy", it.fy.toDouble())
                    .put("w", it.w)
                    .put("h", it.h)
                    .put("rot", it.rot)
            )
        }
        return arr.toString()
    }

    private fun curKey(slot: String) = if (slot == LOCK) "currentLock" else "current"

    /** 該畫面實際使用的素材。鎖定畫面沒有自己指定時，跟隨主畫面。 */
    fun currentId(slot: String = HOME): String? {
        val own = sp.getString(curKey(slot), null)
        return if (own != null || slot != LOCK) own else sp.getString(curKey(HOME), null)
    }

    /** 該畫面自己指定的素材（不含跟隨）。 */
    fun ownId(slot: String): String? = sp.getString(curKey(slot), null)

    fun setCurrent(id: String, slot: String = HOME) {
        sp.edit().putString(curKey(slot), id).apply()
    }

    /** 讓鎖定畫面改回跟隨主畫面。 */
    fun clearOwn(slot: String) {
        sp.edit().remove(curKey(slot)).apply()
    }

    fun add(item: Item, slot: String = HOME) {
        sp.edit()
            .putString("items", toJson(items() + item))
            .putString(curKey(slot), item.id)
            .apply()
    }

    fun remove(id: String) {
        val list = items()
        val target = list.firstOrNull { it.id == id } ?: return
        fileOf(target).delete()
        thumbOf(target).delete()
        val rest = list.filter { it.id != id }
        val ed = sp.edit().putString("items", toJson(rest))
        for (slot in listOf(HOME, LOCK)) {
            if (ownId(slot) == id) {
                if (rest.isEmpty() || slot == LOCK) ed.remove(curKey(slot))
                else ed.putString(curKey(slot), rest.first().id)
            }
        }
        ed.apply()
    }

    fun updateFocus(id: String, fx: Float, fy: Float) {
        val list = items().map { if (it.id == id) it.copy(fx = fx, fy = fy) else it }
        sp.edit().putString("items", toJson(list)).apply()
    }

    /** 把素材順時針轉 [delta] 度（-90 = 向左、+90 = 向右），構圖焦點一併換算到轉後的畫面。 */
    fun rotate(id: String, delta: Int) {
        val list = items().map {
            if (it.id != id) it else {
                val d = ((delta % 360) + 360) % 360
                var fx = it.fx
                var fy = it.fy
                when (d) {
                    90 -> { val nx = 1f - fy; val ny = fx; fx = nx; fy = ny }
                    270 -> { val nx = fy; val ny = 1f - fx; fx = nx; fy = ny }
                    180 -> { fx = 1f - fx; fy = 1f - fy }
                }
                it.copy(rot = (it.rot + d) % 360, fx = fx, fy = fy)
            }
        }
        sp.edit().putString("items", toJson(list)).apply()
    }

    private fun rotKey(slot: String) = if (slot == LOCK) "lastRotateLock" else "lastRotate"

    fun lastRotate(slot: String = HOME): Long = sp.getLong(rotKey(slot), 0L)

    fun markRotated(slot: String = HOME) {
        sp.edit().putLong(rotKey(slot), System.currentTimeMillis()).apply()
    }

    fun fileOf(item: Item): File = File(dir, "${item.id}.${item.ext}")

    fun thumbOf(item: Item): File = File(dir, "${item.id}.thumb.jpg")

    companion object {
        const val HOME = "home"
        const val LOCK = "lock"
    }
}
