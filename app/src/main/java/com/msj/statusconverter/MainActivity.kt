package com.msj.statusconverter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.msj.statusconverter.ui.ConverterScreen
import com.msj.statusconverter.ui.theme.MsjTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MsjTheme {
                ConverterScreen()
            }
        }
    }
}
