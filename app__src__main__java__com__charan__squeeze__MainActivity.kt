package com.charan.squeeze

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.charan.squeeze.ui.App
import com.charan.squeeze.ui.SqueezeTheme

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            SqueezeTheme {
                val state by vm.state.collectAsStateWithLifecycle()
                App(vm, state)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshAccess()
    }
}
