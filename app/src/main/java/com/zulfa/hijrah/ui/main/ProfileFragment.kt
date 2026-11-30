package com.zulfa.hijrah.ui.main

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.google.firebase.auth.FirebaseAuth
import com.zulfa.hijrah.data.ReminderPrefs
import com.zulfa.hijrah.databinding.FragmentProfileBinding
import com.zulfa.hijrah.notif.ReminderScheduler
import com.zulfa.hijrah.ui.auth.LoginActivity

class ProfileFragment : Fragment() {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val user = FirebaseAuth.getInstance().currentUser
        binding.tvProfileName.text = user?.displayName?.takeIf { it.isNotBlank() } ?: "-"
        binding.tvProfileEmail.text = user?.email ?: "-"

        binding.btnLogout.setOnClickListener {
            // Pengingat terikat pada sesi login, jadi dimatikan saat keluar
            ReminderScheduler.cancelAll(requireContext())
            ReminderPrefs.setEnabled(requireContext(), false)
            FirebaseAuth.getInstance().signOut()
            startActivity(Intent(requireContext(), LoginActivity::class.java))
            requireActivity().finish()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}