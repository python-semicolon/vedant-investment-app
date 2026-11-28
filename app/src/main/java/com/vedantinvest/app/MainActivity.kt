package com.vedantinvest.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.vedantinvest.app.ui.VedantRoot
import com.vedantinvest.app.ui.theme.VedantTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VedantTheme {
                VedantRoot()
            }
        }
    }
}
