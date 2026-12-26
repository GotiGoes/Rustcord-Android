package app.rustcord.android.ui

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject

data class CaptchaChallenge(
    val siteKey: String,
    val rqData: String,
    val rqToken: String,
    val sessionId: String
) {
    companion object {
        fun fromError(error: String): CaptchaChallenge? {
            if (!error.contains("CAPTCHA:")) return null
            return runCatching {
                val json = JSONObject(error.substringAfter("CAPTCHA:"))
                val key = json.getString("captcha_sitekey")
                require(json.optString("captcha_service", "hcaptcha") == "hcaptcha")
                require(key.matches(Regex("[A-Za-z0-9_-]{1,64}")))
                CaptchaChallenge(
                    key,
                    json.optString("captcha_rqdata"),
                    json.optString("captcha_rqtoken"),
                    json.optString("captcha_session_id")
                )
            }.getOrNull()
        }
    }
}

object CaptchaGate {
    var challenge by mutableStateOf<CaptchaChallenge?>(null)
        private set
    private var onSolved: (String) -> Unit = {}

    fun show(next: CaptchaChallenge, solved: (String) -> Unit) {
        onSolved = solved
        challenge = next
    }

    fun dismiss() {
        challenge = null
    }

    fun solve(token: String) {
        val current = challenge ?: return
        challenge = null
        onSolved(
            JSONObject()
                .put("key", token)
                .put("rqtoken", current.rqToken)
                .put("session_id", current.sessionId)
                .toString()
        )
    }
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
fun CaptchaDialog() {
    val challenge = CaptchaGate.challenge ?: return
    val html = """
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <body style="margin:0;display:flex;justify-content:center">
        <div id="c"></div>
        <script>
        function ready() {
          var id = hcaptcha.render("c", {
            sitekey: "${challenge.siteKey}", theme: "dark", size: "compact",
            callback: function (t) { Captcha.solved(t); }
          });
          var data = ${JSONObject.quote(challenge.rqData)};
          if (data) hcaptcha.setData(id, { rqdata: data });
        }
        </script>
        <script src="https://js.hcaptcha.com/1/api.js?render=explicit&onload=ready" async defer></script>
    """.trimIndent()
    AlertDialog(
        onDismissRequest = { CaptchaGate.dismiss() },
        title = { Text("Verify you're human") },
        text = {
            AndroidView(
                modifier = Modifier.fillMaxWidth().height(420.dp),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        addJavascriptInterface(object {
                            @JavascriptInterface
                            fun solved(token: String) {
                                post { CaptchaGate.solve(token) }
                            }
                        }, "Captcha")
                        loadDataWithBaseURL("https://discord.com", html, "text/html", "utf-8", null)
                    }
                },
                onRelease = { it.destroy() }
            )
        },
        confirmButton = { TextButton(onClick = { CaptchaGate.dismiss() }) { Text("Cancel") } }
    )
}
