package br.com.mangaq

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import br.com.mangaq.ui.navigation.AppNav
import br.com.mangaq.ui.theme.MangaQTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MangaQTheme { AppNav() } }
    }
}

/** Acesso ao container a partir de qualquer Composable. */
@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as MangaQApp).container
