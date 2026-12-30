package com.company.gymme

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.company.gymme.navigation.LaunchRequests
import com.company.gymme.navigation.LaunchTarget
import com.company.gymme.navigation.RootNavHost
import com.company.gymme.ui.theme.GymCoachTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject lateinit var launchRequests: LaunchRequests

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A recreated activity still has its first intent: that one was answered already.
        if (savedInstanceState == null) launchRequests.open(LaunchTarget.from(intent))
        enableEdgeToEdge()
        setContent {
            GymCoachTheme {
                RootNavHost()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        launchRequests.open(LaunchTarget.from(intent))
    }
}
