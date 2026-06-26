package com.dualscreen

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<CardView>(R.id.card_host).setOnClickListener {
            startActivity(Intent(this, HostActivity::class.java))
        }
        findViewById<CardView>(R.id.card_display).setOnClickListener {
            startActivity(Intent(this, DisplayActivity::class.java))
        }
    }
}
