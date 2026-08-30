package com.kyanro.sim_speed_viewer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.kyanro.sim_speed_viewer.ui.MainViewModel
import com.kyanro.sim_speed_viewer.ui.SimSpeedApp
import com.kyanro.sim_speed_viewer.ui.theme.SimSpeedViewerTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SimSpeedViewerTheme {
                SimSpeedApp(viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }
}
