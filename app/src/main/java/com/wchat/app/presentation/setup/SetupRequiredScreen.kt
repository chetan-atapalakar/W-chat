package com.wchat.app.presentation.setup

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun SetupRequiredScreen() {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(28.dp), verticalArrangement = Arrangement.Center) {
            Text("W Chat", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(12.dp))
            Text("Connect a Supabase project to enable real accounts.")
            Spacer(Modifier.height(16.dp))
            Text("1. Create local.properties in the project root.")
            Text("2. Set SUPABASE_URL to your project URL.")
            Text("3. Set SUPABASE_PUBLISHABLE_KEY to your publishable key.")
            Text("4. Sync Gradle and run the app.")
        }
    }
}
