package com.jarvis.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.WindowManager
import android.webkit.*
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var tts: TextToSpeech
    private var rec: SpeechRecognizer? = null
    private var idAtual = 0

    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        tts = TextToSpeech(this) {
            tts.language = Locale("pt", "BR")
            tts.setPitch(0.9f)
            try {
                tts.voices?.filter { it.locale.language == "pt" && it.locale.country == "BR" && !it.isNetworkConnectionRequired }
                    ?.sortedWith(compareByDescending<android.speech.tts.Voice> { it.name.contains("ptd") }.thenByDescending { it.quality })
                    ?.firstOrNull()?.let { v -> tts.voice = v }
            } catch (e: Exception) {}
            tts.setSpeechRate(0.97f)
        }
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = js("window._falou&&_falou()")
            @Deprecated("antigo")
            override fun onError(id: String?) = js("window._falou&&_falou()")
        })
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                try { startActivity(Intent(Intent.ACTION_VIEW, r.url)) } catch (e: Exception) {}
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(p: PermissionRequest) =
                p.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
        }
        web.addJavascriptInterface(Ponte(), "Nativo")
        setContentView(web)
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR, Manifest.permission.READ_CONTACTS), 1)
        web.loadUrl("file:///android_asset/index.html")
    }

    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) {
        if (g.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED)
            js("setTimeout(()=>{if(modo!=='on')ligar()},800)")
    }

    private fun js(codigo: String) = runOnUiThread { web.evaluateJavascript(codigo, null) }

    private fun fim(id: Int, texto: String, erro: String) {
        if (id != idAtual) return
        js("window._ouviu&&_ouviu($id,${org.json.JSONObject.quote(texto)},'$erro')")
    }

    private fun prefs() = getSharedPreferences("jarvis", MODE_PRIVATE)

    private fun consultar(sistema: String, msgs: org.json.JSONArray, web: Boolean = true): String {
        fun obj(vararg p: Pair<String, Any>) = org.json.JSONObject().apply { p.forEach { put(it.first, it.second) } }
        fun arr(vararg v: Any) = org.json.JSONArray().apply { v.forEach { put(it) } }
        val chave = prefs().getString("chave", "")!!
        val groq = chave.startsWith("gsk_")
        val todas = (0 until msgs.length()).map { msgs.getJSONObject(it) }
        val corpo = if (groq) {
            val lista = arr(obj("role" to "system", "content" to sistema))
            todas.forEach { lista.put(it) }
            obj("model" to "openai/gpt-oss-120b", "messages" to lista)
        } else {
            val lista = arr()
            todas.forEach { lista.put(obj("role" to if (it.getString("role") == "assistant") "model" else "user",
                "parts" to arr(obj("text" to it.getString("content"))))) }
            obj("systemInstruction" to obj("parts" to arr(obj("text" to sistema))), "contents" to lista)
                .apply { if (web) put("tools", arr(obj("google_search" to obj()))) }
        }
        val url = if (groq) "https://api.groq.com/openai/v1/chat/completions"
            else "https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-latest:generateContent"
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 15000
        c.readTimeout = 45000
        c.setRequestProperty("Content-Type", "application/json")
        if (groq) c.setRequestProperty("Authorization", "Bearer $chave")
        else c.setRequestProperty("x-goog-api-key", chave)
        c.outputStream.use { it.write(corpo.toString().toByteArray()) }
        if (web && !groq && c.responseCode >= 400) return consultar(sistema, msgs, false)
        val r = org.json.JSONObject(c.inputStream.bufferedReader().readText())
        return if (groq) r.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
            else r.getJSONArray("candidates").getJSONObject(0).getJSONObject("content")
                .getJSONArray("parts").let { p -> (0 until p.length()).joinToString("") { p.getJSONObject(it).optString("text") } }
    }

    inner class Ponte {
        @JavascriptInterface
        fun velocidade(v: Float) { tts.setSpeechRate(v) }

        @JavascriptInterface
        fun tom(v: Float) { tts.setPitch(v) }

        @JavascriptInterface
        fun vozes(): String {
            val lista = org.json.JSONArray()
            try { tts.voices?.filter { it.locale.language == "pt" }?.forEach {
                lista.put(org.json.JSONObject().put("name", it.name).put("lang", it.locale.toLanguageTag())) } }
            catch (e: Exception) {}
            return lista.toString()
        }

        @JavascriptInterface
        fun usarVoz(nome: String) {
            try { tts.voices?.firstOrNull { it.name == nome }?.let { v -> tts.voice = v } } catch (e: Exception) {}
        }

        @JavascriptInterface
        fun temChave() = !prefs().getString("chave", "").isNullOrEmpty()

        @JavascriptInterface
        fun chave() = runOnUiThread {
            val campo = android.widget.EditText(this@MainActivity)
            campo.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            android.app.AlertDialog.Builder(this@MainActivity)
                .setTitle("Cole a chave do Gemini").setView(campo)
                .setPositiveButton("Salvar") { _, _ ->
                    prefs().edit().putString("chave", campo.text.toString().trim()).apply() }
                .setNegativeButton("Cancelar", null).show()
        }

        @JavascriptInterface
        fun perguntar(sistema: String, conversa: String) {
            Thread {
                var certo = true
                val texto = try { consultar(sistema, org.json.JSONArray(conversa)) }
                    catch (e: Exception) { certo = false; "A IA não respondeu. Confira a chave e a internet." }
                js("window._ia&&_ia($certo,${org.json.JSONObject.quote(texto)})")
            }.start()
        }

        @JavascriptInterface
        fun ouvir(id: Int) = runOnUiThread {
            idAtual = id
            rec?.destroy()
            if (!SpeechRecognizer.isRecognitionAvailable(this@MainActivity)) {
                fim(id, "", "service-not-allowed")
                return@runOnUiThread
            }
            val r = SpeechRecognizer.createSpeechRecognizer(this@MainActivity)
            rec = r
            r.setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle) = fim(id,
                    b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: "", "")
                override fun onError(e: Int) = fim(id, "", when (e) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "no-speech"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "not-allowed"
                    else -> "codigo-$e"
                })
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(b: Bundle?) {}
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L))
        }

        @JavascriptInterface
        fun parar() = runOnUiThread {
            rec?.destroy()
            rec = null
            fim(idAtual, "", "aborted")
        }

        @JavascriptInterface
        fun falar(t: String) { tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "j") }

        @JavascriptInterface
        fun calar() { tts.stop() }

        @JavascriptInterface
        fun comando(nome: String, arg: String): String = try {
            val audio = getSystemService(AUDIO_SERVICE) as AudioManager
            when (nome) {
                "lanterna" -> {
                    val cm = getSystemService(CAMERA_SERVICE) as CameraManager
                    val id = cm.cameraIdList.first {
                        cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
                    cm.setTorchMode(id, arg == "1")
                    "Feito."
                }
                "volume" -> {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                        if (arg == "1") AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI)
                    "Volume ajustado."
                }
                "midia" -> {
                    val k = when (arg) { "prox" -> KeyEvent.KEYCODE_MEDIA_NEXT
                        "ant" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                        else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE }
                    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, k))
                    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, k))
                    "Certo."
                }
                "ajustesVoz" -> { abrir(Intent("com.android.settings.TTS_SETTINGS")); "" }
                "timer" -> {
                    abrir(Intent(AlarmClock.ACTION_SET_TIMER)
                        .putExtra(AlarmClock.EXTRA_LENGTH, arg.toInt()).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                    "Timer marcado no relógio do celular."
                }
                "agenda" -> agenda(arg.toInt())
                "marcar" -> marcar(arg.substringBefore("|").toLong(), arg.substringAfter("|"))
                "contato" -> contato(arg)
                "bateria" -> "A bateria está em " + (getSystemService(BATTERY_SERVICE) as BatteryManager)
                    .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) + " por cento."
                "alarme" -> {
                    val (h, min) = arg.split(":").map { it.toInt() }
                    abrir(Intent(AlarmClock.ACTION_SET_ALARM)
                        .putExtra(AlarmClock.EXTRA_HOUR, h).putExtra(AlarmClock.EXTRA_MINUTES, min))
                    "Abrindo o relógio com o alarme."
                }
                "ligar" -> { abrir(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(arg)))); "Toque para ligar." }
                "sms" -> { abrir(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", arg)); "Escolha o contato e envie." }
                "camera" -> { abrir(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)); "Abrindo a câmera." }
                "ajustes" -> {
                    abrir(Intent(when (arg) { "wifi", "wi-fi" -> Settings.ACTION_WIFI_SETTINGS
                        "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                        else -> Settings.ACTION_SETTINGS }))
                    "Abrindo os ajustes."
                }
                "app" -> {
                    val lista = packageManager.queryIntentActivities(
                        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    val nomes = lista.map { it.loadLabel(packageManager).toString().lowercase() to it.activityInfo.packageName }
                    val achado = nomes.firstOrNull { it.first == arg.lowercase() }
                        ?: nomes.firstOrNull { arg.length > 2 && it.first.contains(arg.lowercase()) }
                    if (achado == null) "" else {
                        abrir(packageManager.getLaunchIntentForPackage(achado.second)!!)
                        "Abrindo " + achado.first + "."
                    }
                }
                else -> ""
            }
        } catch (e: Exception) { "Este celular não permitiu essa ação." }

        private fun abrir(i: Intent) = startActivity(i)

        private fun agenda(dias: Int): String {
            val c = java.util.Calendar.getInstance()
            c.add(java.util.Calendar.DATE, dias)
            c.set(java.util.Calendar.HOUR_OF_DAY, 0)
            c.set(java.util.Calendar.MINUTE, 0)
            val inicio = c.timeInMillis
            val url = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon()
            android.content.ContentUris.appendId(url, inicio)
            android.content.ContentUris.appendId(url, inicio + 86399000L)
            val itens = mutableListOf<String>()
            contentResolver.query(url.build(), arrayOf("title", "begin", "allDay"), null, null, "begin")?.use {
                while (it.moveToNext()) {
                    val hora = if (it.getInt(2) == 1) "" else
                        " às " + java.text.SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(java.util.Date(it.getLong(1)))
                    itens.add((it.getString(0) ?: "sem título") + hora)
                }
            }
            return if (itens.isEmpty()) "Nada na agenda." else "Na agenda: " + itens.joinToString("; ")
        }

        private fun marcar(inicio: Long, titulo: String): String {
            val cal = android.provider.CalendarContract.Calendars.CONTENT_URI
            val id = contentResolver.query(cal, arrayOf("_id"), "calendar_access_level >= 500 AND visible = 1",
                null, "isPrimary DESC")?.use { if (it.moveToFirst()) it.getLong(0) else null } ?: return ""
            val evento = android.content.ContentValues().apply {
                put("calendar_id", id)
                put("title", titulo)
                put("dtstart", inicio)
                put("dtend", inicio + 3600000L)
                put("eventTimezone", java.util.TimeZone.getDefault().id)
            }
            val uri = contentResolver.insert(android.provider.CalendarContract.Events.CONTENT_URI, evento) ?: return ""
            contentResolver.insert(android.provider.CalendarContract.Reminders.CONTENT_URI, android.content.ContentValues().apply {
                put("event_id", uri.lastPathSegment!!.toLong())
                put("minutes", 10)
                put("method", 1)
            })
            return "ok"
        }

        private fun contato(nome: String): String {
            val p = android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            contentResolver.query(p, arrayOf("data1"), "display_name LIKE ?", arrayOf("%$nome%"), null)?.use {
                if (it.moveToFirst()) return it.getString(0)
            }
            return ""
        }
    }

    override fun onDestroy() {
        rec?.destroy()
        tts.shutdown()
        super.onDestroy()
    }
}
