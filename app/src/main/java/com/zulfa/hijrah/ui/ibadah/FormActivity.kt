package com.zulfa.hijrah.ui.ibadah

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.zulfa.hijrah.R
import com.zulfa.hijrah.data.IbadahOptions
import com.zulfa.hijrah.databinding.ActivityFormBinding
import java.util.Date

class FormActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_ID = "extra_id"
        const val EXTRA_JENIS = "extra_jenis"
        const val EXTRA_TANGGAL = "extra_tanggal"
        const val EXTRA_STATUS = "extra_status"
        const val EXTRA_CATATAN = "extra_catatan"

        private const val KEY_MILLIS = "key_millis"
        private const val TAG_DATE = "date"
        private const val SAVE_TIMEOUT_MS = 5000L
    }

    private lateinit var binding: ActivityFormBinding
    private var selectedMillis = MaterialDatePicker.todayInUtcMilliseconds()
    private var editId: String? = null

    // Penanda bahwa proses simpan sudah selesai (berhasil, gagal, atau waktu habis)
    private var saveDone = false
    private val handler = Handler(Looper.getMainLooper())
    private val offlineRunnable = Runnable {
        if (!saveDone) {
            saveDone = true
            Toast.makeText(this, R.string.save_offline, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFormBinding.inflate(layoutInflater)
        setContentView(binding.root)

        editId = intent.getStringExtra(EXTRA_ID)
        if (editId != null) {
            // Mode ubah: isi form dengan data yang ada
            binding.tvFormTitle.setText(R.string.form_edit_title)
            binding.actJenis.setText(intent.getStringExtra(EXTRA_JENIS), false)
            binding.actStatus.setText(intent.getStringExtra(EXTRA_STATUS), false)
            binding.etCatatan.setText(intent.getStringExtra(EXTRA_CATATAN))
            selectedMillis = intent.getLongExtra(EXTRA_TANGGAL, selectedMillis)
        } else {
            binding.actStatus.setText(IbadahOptions.STATUS[0], false)
        }

        // Setelah layar diputar, pulihkan tanggal yang tadi dipilih
        if (savedInstanceState != null) {
            selectedMillis = savedInstanceState.getLong(KEY_MILLIS, selectedMillis)
        }
        binding.etTanggal.setText(IbadahOptions.formatTanggal(selectedMillis))

        // Kalau dialog tanggal masih terbuka saat layar diputar, sambungkan lagi listener-nya
        @Suppress("UNCHECKED_CAST")
        (supportFragmentManager.findFragmentByTag(TAG_DATE) as? MaterialDatePicker<Long>)
            ?.let { attachPickerListener(it) }

        binding.etTanggal.setOnClickListener { showDatePicker() }
        binding.btnSave.setOnClickListener { save() }
        binding.btnCancel.setOnClickListener { finish() }
    }

    // Adapter dropdown dipasang di sini: setelah layar diputar, teks yang dipulihkan
    // bisa membuat daftar pilihan tersaring menjadi satu item saja.
    override fun onResume() {
        super.onResume()
        binding.actJenis.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_list_item_1, IbadahOptions.JENIS)
        )
        binding.actStatus.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_list_item_1, IbadahOptions.STATUS)
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(KEY_MILLIS, selectedMillis)
    }

    private fun showDatePicker() {
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(R.string.pick_date)
            .setSelection(selectedMillis)
            .build()
        attachPickerListener(picker)
        picker.show(supportFragmentManager, TAG_DATE)
    }

    private fun attachPickerListener(picker: MaterialDatePicker<Long>) {
        picker.addOnPositiveButtonClickListener { millis ->
            selectedMillis = millis
            binding.etTanggal.setText(IbadahOptions.formatTanggal(millis))
        }
    }

    private fun validate(jenis: String, status: String): Boolean {
        binding.tilJenis.error = null
        binding.tilStatus.error = null
        var valid = true
        if (jenis.isEmpty()) {
            binding.tilJenis.error = getString(R.string.err_jenis_empty)
            valid = false
        }
        if (status.isEmpty()) {
            binding.tilStatus.error = getString(R.string.err_status_empty)
            valid = false
        }
        return valid
    }

    private fun save() {
        val jenis = binding.actJenis.text.toString().trim()
        val status = binding.actStatus.text.toString().trim()
        val catatan = binding.etCatatan.text.toString().trim()

        if (!validate(jenis, status)) return

        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val data = hashMapOf(
            "jenis" to jenis,
            "tanggal" to Timestamp(Date(selectedMillis)),
            "status" to status,
            "catatan" to catatan
        )
        val collection = FirebaseFirestore.getInstance()
            .collection("users").document(uid).collection("ibadah")

        setLoading(true)
        saveDone = false
        // Kalau server belum menjawab dalam 5 detik, tampilkan pesan offline
        handler.postDelayed(offlineRunnable, SAVE_TIMEOUT_MS)

        val id = editId
        if (id == null) {
            collection.add(data)
                .addOnSuccessListener { onSaved(R.string.save_success) }
                .addOnFailureListener { onSaveFailed() }
        } else {
            collection.document(id).set(data)
                .addOnSuccessListener { onSaved(R.string.update_success) }
                .addOnFailureListener { onSaveFailed() }
        }
    }

    private fun onSaved(messageRes: Int) {
        if (saveDone) return // sudah ditangani oleh pesan offline
        saveDone = true
        handler.removeCallbacks(offlineRunnable)
        Toast.makeText(this, messageRes, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun onSaveFailed() {
        if (saveDone) return
        saveDone = true
        handler.removeCallbacks(offlineRunnable)
        setLoading(false)
        Toast.makeText(this, R.string.err_save, Toast.LENGTH_LONG).show()
    }

    private fun setLoading(loading: Boolean) {
        binding.progress.visibility = if (loading) View.VISIBLE else View.GONE
        binding.btnSave.isEnabled = !loading
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(offlineRunnable)
    }
}