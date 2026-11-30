package com.zulfa.hijrah.ui.main

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.zulfa.hijrah.R
import com.zulfa.hijrah.data.IbadahOptions
import com.zulfa.hijrah.data.IbadahRecord
import com.zulfa.hijrah.databinding.FragmentHistoryBinding
import com.zulfa.hijrah.ui.auth.LoginActivity
import com.zulfa.hijrah.ui.ibadah.DetailActivity
import com.zulfa.hijrah.ui.ibadah.FormActivity
import com.zulfa.hijrah.ui.ibadah.IbadahAdapter

class HistoryFragment : Fragment() {

    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: HistoryViewModel
    private val adapter = IbadahAdapter { record -> openDetail(record) }
    private var listener: ListenerRegistration? = null

    // Semua data dari Firestore disimpan di sini, filter dijalankan di aplikasi
    private var allRecords: List<IbadahRecord> = emptyList()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHistoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewModel = ViewModelProvider(this)[HistoryViewModel::class.java]

        binding.rvIbadah.layoutManager = LinearLayoutManager(requireContext())
        binding.rvIbadah.adapter = adapter

        setupFilters()

        binding.fabAdd.setOnClickListener {
            startActivity(Intent(requireContext(), FormActivity::class.java))
        }
    }

    // ---------- Filter ----------

    private fun setupFilters() {
        val allJenis = getString(R.string.filter_all_jenis)

        // Tampilan filter diisi dari ViewModel, jadi tetap sama setelah layar diputar
        binding.actFilterJenis.setText(
            viewModel.filterJenis.ifEmpty { allJenis }, false
        )
        binding.actFilterJenis.setOnItemClickListener { parent, _, position, _ ->
            val selected = parent.getItemAtPosition(position) as String
            viewModel.filterJenis = if (selected == allJenis) "" else selected
            applyFilter()
        }

        binding.chipGroupStatus.check(chipIdFor(viewModel.filterStatus))
        binding.chipGroupStatus.setOnCheckedStateChangeListener { _, checkedIds ->
            viewModel.filterStatus = when (checkedIds.firstOrNull()) {
                R.id.chipSelesai -> IbadahOptions.STATUS[0]
                R.id.chipTerlewat -> IbadahOptions.STATUS[1]
                R.id.chipQadha -> IbadahOptions.STATUS[2]
                else -> ""
            }
            applyFilter()
        }
    }

    // Adapter dropdown dipasang ulang di sini: setelah layar diputar, teks yang dipulihkan
    // bisa membuat daftar pilihan tersaring menjadi satu item saja.
    override fun onResume() {
        super.onResume()
        val items = listOf(getString(R.string.filter_all_jenis)) + IbadahOptions.JENIS
        binding.actFilterJenis.setAdapter(
            ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, items)
        )
    }

    private fun chipIdFor(status: String): Int = when (status) {
        IbadahOptions.STATUS[0] -> R.id.chipSelesai
        IbadahOptions.STATUS[1] -> R.id.chipTerlewat
        IbadahOptions.STATUS[2] -> R.id.chipQadha
        else -> R.id.chipAll
    }

    private fun applyFilter() {
        val b = _binding ?: return
        val filtered = allRecords.filter { record ->
            (viewModel.filterJenis.isEmpty() || record.jenis == viewModel.filterJenis) &&
                    (viewModel.filterStatus.isEmpty() || record.status == viewModel.filterStatus)
        }
        adapter.submitList(filtered)

        when {
            allRecords.isEmpty() -> showMessage(getString(R.string.empty_list))
            filtered.isEmpty() -> showMessage(getString(R.string.empty_filter))
            else -> b.tvEmpty.visibility = View.GONE
        }
    }

    // ---------- Data Firestore ----------

    // Mulai mendengarkan data saat layar terlihat, berhenti saat tidak terlihat
    override fun onStart() {
        super.onStart()
        startListening()
    }

    override fun onStop() {
        super.onStop()
        listener?.remove()
    }

    private fun startListening() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            startActivity(Intent(requireContext(), LoginActivity::class.java))
            requireActivity().finish()
            return
        }

        binding.progress.visibility = View.VISIBLE
        binding.tvEmpty.visibility = View.GONE

        listener = FirebaseFirestore.getInstance()
            .collection("users").document(uid).collection("ibadah")
            .orderBy("tanggal", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                val b = _binding ?: return@addSnapshotListener
                b.progress.visibility = View.GONE

                if (error != null) {
                    showMessage(getString(R.string.err_load))
                    return@addSnapshotListener
                }

                // copy(id = doc.id) memastikan id dokumen pasti terisi
                allRecords = snapshot?.documents.orEmpty().mapNotNull { doc ->
                    doc.toObject(IbadahRecord::class.java)?.copy(id = doc.id)
                }
                applyFilter()
            }
    }

    private fun openDetail(record: IbadahRecord) {
        startActivity(
            Intent(requireContext(), DetailActivity::class.java)
                .putExtra(DetailActivity.EXTRA_ID, record.id)
        )
    }

    private fun showMessage(text: String) {
        val b = _binding ?: return
        b.tvEmpty.text = text
        b.tvEmpty.visibility = View.VISIBLE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}