package nl.ourhaven.retrohaven

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.concurrent.Executors

fun AppCompatActivity.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

class LoginActivity : AppCompatActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(40), dp(24), dp(24))
        }

        col.addView(TextView(this).apply {
            text = "Retro Haven"
            textSize = 30f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        col.addView(TextView(this).apply {
            text = "Koppel de app met je RomM-account."
            textSize = 16f
            setTextColor(Color.parseColor("#9AA0A6"))
            setPadding(0, dp(4), 0, dp(20))
        })

        col.addView(TextView(this).apply {
            text = "1. Open RomM in je browser en log in.\n" +
                "2. Ga naar Instellingen > Client API Tokens en maak een token (leesrechten is genoeg, " +
                "ook de rechten voor spelen als die er zijn).\n" +
                "3. Druk bij het token op Pair. Je krijgt een code van 8 cijfers (5 minuten geldig).\n" +
                "4. Vul die code hieronder in."
            textSize = 14f
            setTextColor(Color.parseColor("#C8CCD0"))
            setPadding(0, 0, 0, dp(20))
        })

        val urlField = field("Adres van RomM", Store.base(this), InputType.TYPE_TEXT_VARIATION_URI)
        val codeField = field("Koppelcode (8 cijfers)", "", InputType.TYPE_CLASS_TEXT)
        val status = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#FF8A80"))
            setPadding(0, dp(12), 0, dp(12))
        }
        val button = Button(this).apply { text = "Koppelen" }

        button.setOnClickListener {
            val base = urlField.text.toString().trim().trimEnd('/')
            val code = codeField.text.toString().trim()
            if (!base.startsWith("https://")) {
                status.text = "Het adres moet met https:// beginnen."
                return@setOnClickListener
            }
            if (code.length < 6) {
                status.text = "Vul de koppelcode in."
                return@setOnClickListener
            }
            status.setTextColor(Color.parseColor("#9AA0A6"))
            status.text = "Bezig met koppelen..."
            button.isEnabled = false
            io.execute {
                try {
                    val token = Api.exchange(base, code)
                    Store.save(this, base, token)
                    main.post {
                        startActivity(Intent(this, LibraryActivity::class.java))
                        finish()
                    }
                } catch (e: ApiException) {
                    main.post {
                        status.setTextColor(Color.parseColor("#FF8A80"))
                        status.text = if (e.code == 0) e.message else "Koppelen mislukt (fout ${e.code}). Is de code nog geldig?"
                        button.isEnabled = true
                    }
                } catch (e: Exception) {
                    main.post {
                        status.setTextColor(Color.parseColor("#FF8A80"))
                        status.text = "Geen verbinding met de server: ${e.message}"
                        button.isEnabled = true
                    }
                }
            }
        }

        col.addView(urlField)
        col.addView(codeField)
        col.addView(status)
        col.addView(button)

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            isFillViewport = true
            addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
    }

    private fun field(hint: String, value: String, type: Int): EditText = EditText(this).apply {
        this.hint = hint
        setText(value)
        inputType = type
        setTextColor(Color.WHITE)
        setHintTextColor(Color.parseColor("#6B7076"))
        gravity = Gravity.START
        setSingleLine(true)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
}
