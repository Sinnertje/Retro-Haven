package nl.ourhaven.retrohaven.tv

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import nl.ourhaven.retrohaven.Api
import nl.ourhaven.retrohaven.ApiException
import nl.ourhaven.retrohaven.Store
import nl.ourhaven.retrohaven.dp
import java.util.concurrent.Executors

/** Koppelen met de 8-cijferige code van RomM. */
class LoginActivity : AppCompatActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(200), dp(32), dp(200), dp(32))
            setBackgroundColor(Tv.BG)
        }
        col.addView(label("RETRO HAVEN TV", 24f, Tv.ACCENT, true))
        col.addView(
            label("In RomM: Settings > Client API Tokens > Pair. Enter the 8-digit code below.", 14f, Tv.MUTED)
                .margins(t = 8, b = 16)
        )
        fun field(hintText: String, value: String, type: Int) = EditText(this).apply {
            hint = hintText
            setText(value)
            inputType = type
            imeOptions = EditorInfo.IME_ACTION_DONE
            setTextColor(Tv.TEXT)
            setHintTextColor(Tv.MUTED)
            setSingleLine(true)
        }.margins(b = 8, w = -1)
        val url = field("RomM address", Store.base(this), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI) as EditText
        val code = field("Pairing code", "", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) as EditText
        val status = label("", 14f, Tv.STAR)
        val pair = button("Pair", true) {}
        pair.setOnClickListener {
            val base = url.text.toString().trim().trimEnd('/')
            val c = code.text.toString().trim()
            if (!base.startsWith("https://") || c.length < 6) {
                status.text = "Check the address (https://) and the code."
                return@setOnClickListener
            }
            status.text = "Pairing..."
            io.execute {
                try {
                    val token = Api.exchange(base, c)
                    Store.save(this, base, token)
                    main.post {
                        startActivity(Intent(this, HomeActivity::class.java))
                        finish()
                    }
                } catch (e: ApiException) {
                    main.post { status.text = "Pairing failed (error ${e.code}). Is the code still valid?" }
                } catch (e: Exception) {
                    main.post { status.text = "Can't reach the server: ${e.message}" }
                }
            }
        }
        col.addView(url)
        col.addView(code)
        col.addView(pair.margins(t = 8))
        col.addView(status.margins(t = 8))
        setContentView(col)
        code.requestFocus()
    }
}
