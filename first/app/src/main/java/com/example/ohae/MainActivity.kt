package com.example.ohae

import android.os.Bundle
import android.media.AudioManager
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.AppBarConfiguration
import androidx.navigation.ui.setupActionBarWithNavController
import com.example.ohae.data.ThemePreferences
import com.example.ohae.databinding.ActivityMainBinding
import com.example.ohae.ui.GameViewModel
import com.google.android.material.snackbar.Snackbar

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        ThemePreferences(this).applyTheme()
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        enableEdgeToEdge()
        val binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val model = ViewModelProvider(this)[GameViewModel::class.java]
        model.storageError.observe(this) { failed ->
            if (failed) {
                model.acknowledgeStorageError()
                Snackbar.make(binding.root, R.string.storage_error, Snackbar.LENGTH_LONG)
                    .setAction(R.string.retry) { model.retryStorage() }.show()
            }
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard.bottom))
            insets
        }
        setSupportActionBar(binding.toolbar)
        val host = supportFragmentManager.findFragmentById(R.id.nav_host_fragment_content_main) as NavHostFragment
        setupActionBarWithNavController(host.navController, AppBarConfiguration(setOf(R.id.home)))
        host.navController.addOnDestinationChangedListener { _, destination, _ ->
            binding.toolbar.isVisible = destination.id != R.id.home
            binding.toolbar.setTitleTextAppearance(
                this,
                if (destination.id == R.id.settings) R.style.TextAppearance_Ohae_Toolbar_Settings
                else R.style.TextAppearance_Ohae_Toolbar
            )
        }
        binding.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }
    }
}
