package com.tulipeni.examoverlay

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.*
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.*

class FloatingService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var floatingView: View
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var menuLayout: LinearLayout
    private lateinit var mascotContainer: View
    private lateinit var answerText: TextView
    private lateinit var prefs: SharedPreferences
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    
    private var isMenuOpen = false
    private var isGhostMode = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = getSharedPreferences("examoverlay", MODE_PRIVATE)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        floatingView = LayoutInflater.from(this).inflate(R.layout.floating_layout, null)
        
        menuLayout = floatingView.findViewById(R.id.menuLayout)
        mascotContainer = floatingView.findViewById(R.id.mascotContainer)
        answerText = floatingView.findViewById(R.id.answerText)
        
        val btnAutoScan = floatingView.findViewById<Button>(R.id.btnAutoScan)
        val btnGhostMode = floatingView.findViewById<Button>(R.id.btnGhostMode)
        val btnClose = floatingView.findViewById<Button>(R.id.btnClose)

        // Posisi awal di tengah layar (biar menu nggak kepotong)
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        windowManager.addView(floatingView, params)

        // Logika Geser (Drag) & Tap
        mascotContainer.setOnTouchListener(object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f
            private var isDragging = false

            @SuppressLint("ClickableViewAccessibility")
            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        isDragging = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - initialTouchX).toInt()
                        val dy = (event.rawY - initialTouchY).toInt()
                        if (Math.abs(dx) > 10 || Math.abs(dy) > 10) isDragging = true
                        
                        params.x = initialX + dx
                        params.y = initialY + dy
                        windowManager.updateViewLayout(floatingView, params)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!isDragging) {
                            isMenuOpen = !isMenuOpen
                            menuLayout.visibility = if (isMenuOpen) View.VISIBLE else View.GONE
                        }
                        return true
                    }
                }
                return false
            }
        })

        // Tombol Scan AI
        btnAutoScan.setOnClickListener {
            answerText.text = "Scanning layar..."
            scope.launch {
                menuLayout.visibility = View.INVISIBLE
                delay(150)
                val bitmap: Bitmap? = withContext(Dispatchers.IO) {
                    ScreenCaptureService.instance?.captureScreen()
                }
                menuLayout.visibility = View.VISIBLE

                if (bitmap == null) {
                    answerText.text = "Gagal ambil gambar layar."
                    return@launch
                }

                val text = OcrHelper.extractText(bitmap)
                if (text.isBlank()) {
                    answerText.text = "Teks tidak terbaca."
                    return@launch
                }

                answerText.text = "AI sedang berpikir..."
                val answer = AiClient.answer(
                    prefs.getString("apiKey", "") ?: "",
                    prefs.getString("apiBase", "https://api.openai.com/v1") ?: "",
                    prefs.getString("model", "gpt-4o-mini") ?: "",
                    text
                )
                answerText.text = answer
            }
        }

        // Tombol Mode Transparan
        btnGhostMode.setOnClickListener {
            isGhostMode = !isGhostMode
            params.alpha = if (isGhostMode) 0.3f else 1.0f
            
            if (isGhostMode) {
                params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            } else {
                params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            }
            windowManager.updateViewLayout(floatingView, params)
        }

        // Tombol Tutup
        btnClose.setOnClickListener {
            stopSelf()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        if (::floatingView.isInitialized) {
            windowManager.removeView(floatingView)
        }
        super.onDestroy()
    }
}
