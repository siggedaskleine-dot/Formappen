package se.formpoangen

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import se.formpoangen.ui.AppTheme
import se.formpoangen.ui.DetailScreen
import se.formpoangen.ui.ListScreen
import se.formpoangen.ui.MainViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                val vm: MainViewModel = viewModel()
                val selected = vm.selected
                if (selected != null) {
                    BackHandler { vm.selected = null }
                    DetailScreen(vm, selected, onBack = { vm.selected = null })
                } else {
                    ListScreen(vm)
                }
            }
        }
    }
}
