package io.github.nosferatuzodd7.orbislinktv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import io.github.nosferatuzodd7.orbislinktv.ui.OrbisLinkTvApp
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { OrbisLinkTvTheme { OrbisLinkTvApp() } }
    }
}
