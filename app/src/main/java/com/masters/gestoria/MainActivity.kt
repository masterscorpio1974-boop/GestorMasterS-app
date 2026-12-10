package com.masters.gestoria

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.masters.gestoria.llm.ChatViewModel
import com.masters.gestoria.ui.GestorApp
import com.masters.gestoria.ui.GestorViewModel
import com.masters.gestoria.ui.theme.GestorIATheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GestorIATheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val app = LocalContext.current.applicationContext as Application
                    val viewModel: GestorViewModel = viewModel(
                        factory = GestorViewModel.Factory(app)
                    )
                    val chatViewModel: ChatViewModel = viewModel(
                        factory = ChatViewModel.Factory(app, viewModel)
                    )
                    GestorApp(viewModel, chatViewModel)
                }
            }
        }
    }
}
