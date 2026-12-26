package com.sara.assistant

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

const val MODEL = "gemini-3.7-flash"

enum class Mode(val prompt: String, val pitch: Float, val rate: Float) {
    JARVIS_MODE("You are Sara in Jarvis mode: concise, proactive, tactical, system-focused. Reply in Bengali.", 0.95f, 1.1f),
    CARING_GIRLFRIEND_MODE("You are Sara, an adult AI companion: warm, attentive, empathetic, natural Bengali/English code-switching. Be honest that you are an AI if asked, and never guilt the user into staying.", 1.2f, 0.95f)
}

@Entity data class Msg(@PrimaryKey(autoGenerate = true) val id: Long = 0, val role: String, val text: String)
@Entity data class Fact(@PrimaryKey val text: String)
@Dao interface MemoryDao {
    @Query("SELECT * FROM (SELECT * FROM Msg ORDER BY id DESC LIMIT 12) ORDER BY id") suspend fun recent(): List<Msg>
    @Insert suspend fun add(m: Msg)
    @Query("SELECT * FROM Fact") suspend fun facts(): List<Fact>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun remember(f: Fact)
}
@Database(entities = [Msg::class, Fact::class], version = 1, exportSchema = false)
abstract class Db : RoomDatabase() {
    abstract fun dao(): MemoryDao
    companion object {
        @Volatile private var instance: Db? = null
        fun get(c: Context) = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(c.applicationContext, Db::class.java, "sara.db").build().also { instance = it }
        }
    }
}

fun prefs(c: Context) = c.getSharedPreferences("sara", Context.MODE_PRIVATE)
fun mode(c: Context) = Mode.valueOf(prefs(c).getString("mode", Mode.JARVIS_MODE.name)!!)

private fun part(t: String) = JSONArray().put(JSONObject().put("text", t))

suspend fun ask(c: Context, input: String): String = withContext(Dispatchers.IO) {
    try {
        val dao = Db.get(c).dao()
        val contents = JSONArray()
        (dao.recent() + Msg(role = "user", text = input)).forEach {
            contents.put(JSONObject().put("role", it.role).put("parts", part(it.text)))
        }
        val system = mode(c).prompt + "\nKnown about user: " + dao.facts().joinToString { it.text } +
            "\nAnswer ONLY as JSON {\"reply\":string,\"action\":string,\"arg\":string,\"hour\":int,\"minute\":int}. " +
            "action: none, open_app (arg=app name), set_alarm (hour, minute), draft_message (arg=text), wifi, bluetooth, remember (arg=fact the user asked you to keep)."
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", part(system)))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        val http = URL("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent").openConnection() as HttpURLConnection
        http.requestMethod = "POST"; http.doOutput = true
        http.connectTimeout = 15000; http.readTimeout = 60000
        http.setRequestProperty("Content-Type", "application/json")
        http.setRequestProperty("x-goog-api-key", prefs(c).getString("key", ""))
        http.outputStream.use { it.write(body.toString().toByteArray()) }
        if (http.responseCode != 200) return@withContext "Gemini error ${http.responseCode}। API key আর ইন্টারনেট দেখুন।"
        val raw = JSONObject(http.inputStream.bufferedReader().readText())
            .getJSONArray("candidates").getJSONObject(0).getJSONObject("content")
            .getJSONArray("parts").getJSONObject(0).getString("text")
        val json = JSONObject(raw)
        val note = withContext(Dispatchers.Main) { runTool(c, json) }
        if (json.optString("action") == "remember") dao.remember(Fact(json.optString("arg")))
        val reply = json.getString("reply") + note
        dao.add(Msg(role = "user", text = input)); dao.add(Msg(role = "model", text = reply))
        reply
    } catch (e: Exception) { "সমস্যা হয়েছে: ${e.message}" }
}
