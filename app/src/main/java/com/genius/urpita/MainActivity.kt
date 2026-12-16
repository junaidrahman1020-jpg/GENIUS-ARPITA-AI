package com.genius.urpita

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    private val vm: AppVM by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { UrpitaTheme { Root(vm) } }
    }
}

@Composable
fun Root(vm: AppVM) {
    val ui by vm.ui.collectAsState()
    Surface(Modifier.fillMaxSize(), color = Bg) {
        when (val u = ui) {
            Ui.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = Cyan) }
            is Ui.SignedOut -> LoginScreen(vm, u.error)
            is Ui.Ready -> if (u.s.isOwner) AdminApp(vm, u.s) else UserApp(vm, u.s)   // role routing
        }
    }
}

@Composable
fun LoginScreen(vm: AppVM, error: String?) {
    val act = LocalContext.current as Activity
    Column(Modifier.fillMaxSize().padding(28.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Text("GENIUS", fontSize = 18.sp, color = Dim, letterSpacing = 6.sp)
        Text("URPITA AI", fontSize = 40.sp, fontWeight = FontWeight.Black, color = Cyan)
        Spacer(Modifier.height(8.dp))
        Text("Your smart AI assistant", color = Dim)
        Spacer(Modifier.height(40.dp))
        Button(
            onClick = { vm.signIn(act) }, shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(54.dp),
        ) { Text("Continue with Google", fontSize = 16.sp) }
        if (error != null) {
            Spacer(Modifier.height(16.dp))
            Text(error, color = Bad, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(40.dp))
        Text("Created and customized by Safayet Rahman Junaid from Bangladesh", color = Dim, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}
