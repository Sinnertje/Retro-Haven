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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.concurrent.Executors

class LoginActivity : AppCompatActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        Themes.bars(this)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(32), dp(24), dp(24))
        }

        col.addView(ImageView(this).apply {
            setImageResource(R.drawable.logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            roundClip(dp(26).toFloat())
            layoutParams = LinearLayout.LayoutParams(dp(96), dp(96)).apply { bottomMargin = dp(16) }
        })
        col.addView(TextView(this).apply {
            text = "Retro Haven"
            heading(30f)
            setTextColor(C.TEXT)
        })
        col.addView(TextView(this).apply {
            text = "Pair the app with your RomM account."
            textSize = 16f
            setTextColor(C.MUTED)
            setPadding(0, dp(4), 0, dp(20))
        })

        col.addView(TextView(this).apply {
            text = "1. Open RomM in your browser and log in.\n" +
                "2. Go to Settings > Client API Tokens and create a token (leave the checkboxes on, " +
                "except the ones under Administration).\n" +
                "3. Press Pair next to the token. You get an 8-digit code (valid for 5 minutes).\n" +
                "4. Enter that code below."
            textSize = 14f
            setTextColor(C.TEXT)
            setPadding(0, 0, 0, dp(20))
        })

        val urlField = field("RomM address", Store.base(this), InputType.TYPE_TEXT_VARIATION_URI)
        val codeField = field("Pairing code (8 digits)", "", InputType.TYPE_CLASS_TEXT)
        val status = TextView(this).apply {
            textSize = 14f
            setTextColor(C.ERROR)
            setPadding(0, dp(12), 0, dp(12))
        }
        val button = Button(this).apply {
            text = "Pair"
            setTextColor(C.PLAY_TEXT)
            background = roundBg(C.PLAY_BG, dp(24).toFloat())
        }

        button.setOnClickListener {
            val base = urlField.text.toString().trim().trimEnd('/')
            val code = codeField.text.toString().trim()
            if (!base.startsWith("https://")) {
                status.text = "The address must start with https://"
                return@setOnClickListener
            }
            if (code.length < 6) {
                status.text = "Enter the pairing code."
                return@setOnClickListener
            }
            status.setTextColor(C.MUTED)
            status.text = "Pairing..."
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
                        status.setTextColor(C.ERROR)
                        status.text = if (e.code == 0) e.message else "Pairing failed (error ${e.code}). Is the code still valid?"
                        button.isEnabled = true
                    }
                } catch (e: Exception) {
                    main.post {
                        status.setTextColor(C.ERROR)
                        status.text = "Can't reach the server: ${e.message}"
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
            setBackgroundColor(C.BG)
            isFillViewport = true
            addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
    }

    private fun field(hint: String, value: String, type: Int): EditText = EditText(this).apply {
        this.hint = hint
        setText(value)
        inputType = type
        setTextColor(C.TEXT)
        setHintTextColor(C.MUTED)
        gravity = Gravity.START
        setSingleLine(true)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
}
