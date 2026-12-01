package com.lumishelf.app
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lumishelf.app.ui.screens.*
import com.lumishelf.app.ui.theme.LumiShelfTheme
class MainActivity:ComponentActivity(){override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);setContent{LumiShelfTheme{val vm:MainViewModel=viewModel();LumiShelfApp(vm)}}}}
