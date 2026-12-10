package com.example.ohae.ui

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.widget.ImageView
import android.os.Bundle
import android.view.View
import android.widget.RadioGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.example.ohae.R
import com.example.ohae.data.ThemePreferences
import com.example.ohae.domain.Difficulty
import com.example.ohae.domain.GameMode
import com.example.ohae.domain.GameEngine
import com.example.ohae.domain.Outcome
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.chip.ChipGroup

internal fun Fragment.gameModel() = ViewModelProvider(requireActivity())[GameViewModel::class.java]
internal fun difficultyLabel(difficulty: Difficulty) = when (difficulty) {
    Difficulty.EASY -> R.string.easy
    Difficulty.MEDIUM -> R.string.medium
    Difficulty.HARD -> R.string.hard
}
internal fun Fragment.navigateFromHome(destination: Int) {
    findNavController().navigate(destination, null, NavOptions.Builder().setPopUpTo(R.id.home, false).build())
}

class HomeFragment : Fragment(R.layout.fragment_home) {
    private var garland: AnimatedImageDrawable? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val decoration = ImageDecoder.decodeDrawable(
            ImageDecoder.createSource(resources, R.drawable.christmas_garland))
        view.findViewById<ImageView>(R.id.garland).setImageDrawable(decoration)
        garland = (decoration as? AnimatedImageDrawable)?.apply {
            repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        }
        mapOf(R.id.play to R.id.mode, R.id.stats to R.id.stats, R.id.settings to R.id.settings, R.id.rules to R.id.rules)
            .forEach { (button, screen) -> view.findViewById<View>(button).setOnClickListener { findNavController().navigate(screen) } }
    }

    override fun onStart() {
        super.onStart()
        garland?.start()
    }

    override fun onStop() {
        garland?.stop()
        super.onStop()
    }

    override fun onDestroyView() {
        garland?.stop()
        garland = null
        view?.findViewById<ImageView>(R.id.garland)?.setImageDrawable(null)
        super.onDestroyView()
    }
}

class ModeFragment : Fragment(R.layout.fragment_mode) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val model = gameModel()
        val sizes = view.findViewById<ChipGroup>(R.id.board_sizes)
        val options = mapOf(R.id.size_three to 3, R.id.size_four to 4, R.id.size_five to 5)
        fun describeSize() {
            view.findViewById<TextView>(R.id.size_description).text = getString(
                R.string.board_rules_format, model.selectedSize, GameEngine.winLength(model.selectedSize))
        }
        sizes.check(options.entries.first { it.value == model.selectedSize }.key)
        describeSize()
        sizes.setOnCheckedStateChangeListener { _, ids ->
            options[ids.firstOrNull()]?.let { model.selectSize(it); describeSize() }
        }
        view.findViewById<View>(R.id.online).setOnClickListener { findNavController().navigate(R.id.online_lobby) }
        view.findViewById<View>(R.id.computer).setOnClickListener { findNavController().navigate(R.id.difficulty) }
        view.findViewById<View>(R.id.multiplayer).setOnClickListener {
            gameModel().startLocal()
            findNavController().navigate(R.id.game)
        }
    }
}

class DifficultyFragment : Fragment(R.layout.fragment_difficulty) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        mapOf(R.id.easy to Difficulty.EASY, R.id.medium to Difficulty.MEDIUM, R.id.hard to Difficulty.HARD)
            .forEach { (id, difficulty) -> view.findViewById<View>(id).setOnClickListener {
                gameModel().start(difficulty)
                findNavController().navigate(R.id.game)
            } }
    }
}

class ResultFragment : Fragment(R.layout.fragment_result) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val game = gameModel().current
        val (title, description) = when {
            game.mode == GameMode.LOCAL && game.outcome == Outcome.WIN -> R.string.local_win_x to R.string.local_win_x_description
            game.mode == GameMode.LOCAL && game.outcome == Outcome.LOSS -> R.string.local_win_o to R.string.local_win_o_description
            game.outcome == Outcome.WIN -> R.string.win_title to R.string.win_description
            game.outcome == Outcome.LOSS -> R.string.loss_title to R.string.loss_description
            else -> R.string.draw_title to R.string.draw_description
        }
        view.findViewById<TextView>(R.id.title).setText(title)
        view.findViewById<TextView>(R.id.description).setText(if (game.size > 3 && game.outcome == Outcome.WIN) {
            if (game.winLength == 5) {
                if (game.mode == GameMode.LOCAL) R.string.local_five_win_x else R.string.five_win
            } else if (game.mode == GameMode.LOCAL) R.string.local_large_win_x else R.string.large_win
        } else if (game.size > 3 && game.mode == GameMode.LOCAL && game.outcome == Outcome.LOSS) {
            if (game.winLength == 5) R.string.local_five_win_o else R.string.local_large_win_o
        } else description)
        val modeDescription = if (game.mode == GameMode.LOCAL) getString(R.string.local_game_description)
            else getString(R.string.difficulty_format, getString(difficultyLabel(game.difficulty)))
        view.findViewById<TextView>(R.id.details).text = modeDescription + "\n" + getString(R.string.board_rules_format, game.size, game.winLength) + "\n" + getString(R.string.moves_format, game.board.count { it != '_' })
        view.findViewById<View>(R.id.again).setOnClickListener {
            gameModel().restart()
            navigateFromHome(R.id.game)
        }
        view.findViewById<View>(R.id.menu).setOnClickListener { findNavController().popBackStack(R.id.home, false) }
    }
}

class StatsFragment : Fragment(R.layout.fragment_stats) {
    private var mode = GameMode.COMPUTER

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = GameMode.valueOf(savedInstanceState?.getString("statsMode") ?: GameMode.COMPUTER.name)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("statsMode", mode.name)
        super.onSaveInstanceState(outState)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val model = gameModel()
        view.findViewById<View>(R.id.history).setOnClickListener {
            findNavController().navigate(R.id.history, bundleOf("historyMode" to mode.name))
        }
        fun render(state: GameState) {
            val local = mode == GameMode.LOCAL
            val online = mode == GameMode.ONLINE
            val total = if (online) state.onlineTotal else if (local) state.localTotal else state.total
            view.findViewById<TextView>(R.id.wins_label).setText(if (local) R.string.local_x_wins else R.string.wins)
            view.findViewById<TextView>(R.id.losses_label).setText(if (local) R.string.local_o_wins else R.string.losses)
            view.findViewById<TextView>(R.id.wins).text = (if (online) state.onlineWins else if (local) state.localXWins else state.wins).toString()
            view.findViewById<TextView>(R.id.losses).text = (if (online) state.onlineLosses else if (local) state.localOWins else state.losses).toString()
            view.findViewById<TextView>(R.id.draws).text = (if (online) state.onlineDraws else if (local) state.localDraws else state.draws).toString()
            view.findViewById<TextView>(R.id.total).text = if (state.statsLoaded)
                getString(R.string.total_format, total) else getString(R.string.stats_loading)
            view.findViewById<View>(R.id.empty).isVisible = state.statsLoaded && total == 0
            view.findViewById<View>(R.id.reset).isEnabled = state.statsLoaded && state.overallTotal > 0 && !state.resettingStats
        }
        val modes = view.findViewById<ChipGroup>(R.id.stats_modes)
        modes.check(when (mode) { GameMode.LOCAL -> R.id.stats_mode_local; GameMode.ONLINE -> R.id.stats_mode_online; else -> R.id.stats_mode_computer })
        modes.setOnCheckedStateChangeListener { _, ids ->
            mode = when (ids.firstOrNull()) { R.id.stats_mode_local -> GameMode.LOCAL; R.id.stats_mode_online -> GameMode.ONLINE; else -> GameMode.COMPUTER }
            render(model.current)
        }
        model.state.observe(viewLifecycleOwner) { render(it) }
        view.findViewById<View>(R.id.reset).setOnClickListener {
            MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.reset_title).setMessage(R.string.reset_message)
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.reset) { _, _ -> onlineModel().beforeStatisticsReset { model.resetStats() } }.show()
        }
    }
}

class SettingsFragment : Fragment(R.layout.fragment_settings) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val preferences = ThemePreferences(requireContext())
        val group = view.findViewById<RadioGroup>(R.id.themes)
        group.check(when (preferences.mode) {
            AppCompatDelegate.MODE_NIGHT_YES -> R.id.theme_dark
            AppCompatDelegate.MODE_NIGHT_NO -> R.id.theme_light
            else -> R.id.theme_system
        })
        group.setOnCheckedChangeListener { _, checked ->
            preferences.mode = when (checked) {
                R.id.theme_dark -> AppCompatDelegate.MODE_NIGHT_YES
                R.id.theme_light -> AppCompatDelegate.MODE_NIGHT_NO
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
            preferences.applyTheme()
        }
        view.findViewById<MaterialSwitch>(R.id.sound).apply {
            isChecked = preferences.sounds
            setOnCheckedChangeListener { _, enabled -> preferences.sounds = enabled }
        }
        view.findViewById<MaterialSwitch>(R.id.haptic).apply {
            isChecked = preferences.haptics
            setOnCheckedChangeListener { _, enabled -> preferences.haptics = enabled }
        }
    }
}

class RulesFragment : Fragment(R.layout.fragment_rules)
