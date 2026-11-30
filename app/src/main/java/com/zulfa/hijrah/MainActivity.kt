package com.zulfa.hijrah

import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.zulfa.hijrah.databinding.ActivityMainBinding
import com.zulfa.hijrah.ui.auth.LoginActivity
import com.zulfa.hijrah.ui.main.HistoryFragment
import com.zulfa.hijrah.ui.main.HomeFragment
import com.zulfa.hijrah.ui.main.ProfileFragment

class MainActivity : AppCompatActivity() {

    companion object {
        private const val TAG_HOME = "home"
        private const val TAG_HISTORY = "history"
        private const val TAG_PROFILE = "profile"
    }

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (FirebaseAuth.getInstance().currentUser == null) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }

        // Tiga fragment dibuat sekali. Saat layar diputar, FragmentManager memulihkannya
        // sendiri, jadi hanya ditambahkan ketika savedInstanceState kosong.
        if (savedInstanceState == null) {
            val home = HomeFragment()
            val history = HistoryFragment()
            val profile = ProfileFragment()
            supportFragmentManager.beginTransaction()
                .setReorderingAllowed(true)
                .add(R.id.fragmentContainer, home, TAG_HOME)
                .add(R.id.fragmentContainer, history, TAG_HISTORY)
                .add(R.id.fragmentContainer, profile, TAG_PROFILE)
                .hide(history)
                .hide(profile)
                .commit()
        }

        binding.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> showTab(TAG_HOME)
                R.id.nav_history -> showTab(TAG_HISTORY)
                R.id.nav_profile -> showTab(TAG_PROFILE)
                else -> return@setOnItemSelectedListener false
            }
            true
        }

        // Tombol back: dari tab lain kembali ke Beranda dulu, baru keluar dari aplikasi
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.bottomNav.selectedItemId != R.id.nav_home) {
                    binding.bottomNav.selectedItemId = R.id.nav_home
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    // Fragment yang dipilih ditampilkan, sisanya disembunyikan (tidak dibuat ulang)
    private fun showTab(selectedTag: String) {
        val transaction = supportFragmentManager.beginTransaction().setReorderingAllowed(true)
        listOf(TAG_HOME, TAG_HISTORY, TAG_PROFILE).forEach { tag ->
            supportFragmentManager.findFragmentByTag(tag)?.let { fragment ->
                if (tag == selectedTag) transaction.show(fragment) else transaction.hide(fragment)
            }
        }
        transaction.commit()
    }
}