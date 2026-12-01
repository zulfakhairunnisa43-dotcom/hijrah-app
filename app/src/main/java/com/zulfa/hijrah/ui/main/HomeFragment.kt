package com.zulfa.hijrah.ui.main

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.zulfa.hijrah.R
import com.zulfa.hijrah.data.ApiClient
import com.zulfa.hijrah.data.IbadahOptions
import com.zulfa.hijrah.data.PrayerResponse
import com.zulfa.hijrah.data.ReminderPrefs
import com.zulfa.hijrah.databinding.FragmentHomeBinding
import com.zulfa.hijrah.notif.ReminderScheduler
import com.zulfa.hijrah.ui.ibadah.FormActivity
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.util.Calendar
import java.util.Date

class HomeFragment : Fragment() {

    companion object {
        // Ganti sesuai kotamu kalau perlu (contoh: "Banda Aceh", "Medan")
        private const val PRAYER_CITY = "Krueng Geukueh"
        private const val PRAYER_COUNTRY = "Indonesia"
        private const val PRAYER_METHOD = 20 // 20 = Kemenag RI
        private const val TICK_MS = 30_000L
        private const val DAY_MS = 24L * 60 * 60 * 1000
    }

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private var prayerCall: Call<PrayerResponse>? = null
    private var summaryListener: ListenerRegistration? = null

    // Memperbarui hitungan mundur "salat berikutnya" tiap 30 detik
    private val ticker = object : Runnable {
        override fun run() {
            updateNextPrayer()
            _binding?.root?.postDelayed(this, TICK_MS)
        }
    }

    // Hasil dialog izin notifikasi
    private val notifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val b = _binding ?: return@registerForActivityResult
        if (granted) {
            enableReminder()
        } else {
            // Izin ditolak: aplikasi tetap jalan, hanya pengingat yang tidak aktif
            b.reminderRow.switchReminder.isChecked = false
            Toast.makeText(requireContext(), R.string.err_notif_denied, Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val user = FirebaseAuth.getInstance().currentUser
        val name = user?.displayName?.takeIf { it.isNotBlank() } ?: user?.email.orEmpty()
        binding.tvWelcome.text = getString(R.string.welcome_user, name)

        setupReminder()
        binding.prayerCard.btnRetry.setOnClickListener { loadPrayerTimes() }
        binding.btnQuickAdd.setOnClickListener {
            startActivity(Intent(requireContext(), FormActivity::class.java))
        }
        loadPrayerTimes()
    }

    override fun onResume() {
        super.onResume()
        binding.root.removeCallbacks(ticker)
        ticker.run()
    }

    override fun onPause() {
        super.onPause()
        _binding?.root?.removeCallbacks(ticker)
    }

    override fun onStart() {
        super.onStart()
        startSummary()
    }

    override fun onStop() {
        super.onStop()
        summaryListener?.remove()
    }

    // ---------- Salat berikutnya ----------

    private fun updateNextPrayer() {
        val b = _binding ?: return
        val times = ReminderPrefs.getTimes(requireContext())
        val now = Calendar.getInstance()

        var bestName: String? = null
        var bestTime = ""
        var bestMillis = Long.MAX_VALUE
        for ((id, name) in ReminderScheduler.PRAYERS) {
            val time = times[id] ?: continue
            val millis = nextOccurrence(time, now) ?: continue
            if (millis < bestMillis) {
                bestMillis = millis
                bestName = name
                bestTime = time
            }
        }

        if (bestName == null) {
            b.tvNextName.text = getString(R.string.next_prayer_none)
            b.tvNextIn.text = ""
            return
        }

        b.tvNextName.text = getString(R.string.next_prayer_name_time, bestName, bestTime)
        val minutes = ((bestMillis - now.timeInMillis) / 60_000).toInt()
        b.tvNextIn.text = when {
            minutes < 1 -> getString(R.string.next_prayer_soon)
            minutes < 60 -> getString(R.string.next_prayer_in_m, minutes)
            else -> getString(R.string.next_prayer_in_hm, minutes / 60, minutes % 60)
        }
    }

    // Waktu kemunculan berikutnya dari jam "HH:mm" (besok kalau hari ini sudah lewat)
    private fun nextOccurrence(time: String, now: Calendar): Long? {
        val parts = time.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: return null
        val cal = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now.timeInMillis) add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    // ---------- Ringkasan hari ini ----------

    private fun startSummary() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        // Form menyimpan tanggal sebagai tengah malam UTC, jadi rentang hari ini dihitung sama
        val start = MaterialDatePicker.todayInUtcMilliseconds()
        val end = start + DAY_MS

        summaryListener = FirebaseFirestore.getInstance()
            .collection("users").document(uid).collection("ibadah")
            .whereGreaterThanOrEqualTo("tanggal", Timestamp(Date(start)))
            .whereLessThan("tanggal", Timestamp(Date(end)))
            .addSnapshotListener { snapshot, error ->
                val b = _binding ?: return@addSnapshotListener
                if (error != null) return@addSnapshotListener // tab Riwayat sudah menampilkan error

                val docs = snapshot?.documents.orEmpty()
                b.tvCountSelesai.text =
                    docs.count { it.getString("status") == IbadahOptions.STATUS[0] }.toString()
                b.tvCountTerlewat.text =
                    docs.count { it.getString("status") == IbadahOptions.STATUS[1] }.toString()
                b.tvCountQadha.text =
                    docs.count { it.getString("status") == IbadahOptions.STATUS[2] }.toString()
                b.tvSummaryEmpty.visibility = if (docs.isEmpty()) View.VISIBLE else View.GONE
            }
    }

    // ---------- Pengingat (notifikasi) ----------

    private fun setupReminder() {
        val row = binding.reminderRow
        // Status awal diatur SEBELUM listener dipasang supaya tidak memicu dialog izin
        row.switchReminder.isChecked = ReminderPrefs.isEnabled(requireContext())
        row.switchReminder.setOnCheckedChangeListener { _, checked ->
            if (checked) onReminderOn() else onReminderOff()
        }
        row.btnTestReminder.setOnClickListener {
            if (!ReminderPrefs.isEnabled(requireContext())) {
                Toast.makeText(requireContext(), R.string.test_need_enable, Toast.LENGTH_SHORT).show()
            } else {
                ReminderScheduler.scheduleTest(requireContext())
                Toast.makeText(requireContext(), R.string.test_scheduled, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun hasNotifPermission(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(
                    requireContext(), Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED

    private fun onReminderOn() {
        if (hasNotifPermission()) {
            enableReminder()
        } else {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun onReminderOff() {
        ReminderPrefs.setEnabled(requireContext(), false)
        ReminderScheduler.cancelAll(requireContext())
    }

    private fun enableReminder() {
        val context = requireContext()
        ReminderPrefs.setEnabled(context, true)
        ReminderScheduler.ensureChannel(context)

        val times = ReminderPrefs.getTimes(context)
        if (times.isEmpty()) {
            // Jadwal belum pernah dimuat; alarm dipasang otomatis setelah API berhasil
            Toast.makeText(context, R.string.reminder_no_times, Toast.LENGTH_LONG).show()
        } else {
            ReminderScheduler.scheduleAll(context, times)
            Toast.makeText(context, R.string.reminder_on, Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- Jadwal salat (API) ----------

    private fun loadPrayerTimes() {
        val card = binding.prayerCard
        card.progressPrayer.visibility = View.VISIBLE
        card.tvPrayerError.visibility = View.GONE
        card.btnRetry.visibility = View.GONE

        val appContext = requireContext().applicationContext
        val call = ApiClient.prayerApi.getTimings(PRAYER_CITY, PRAYER_COUNTRY, PRAYER_METHOD)
        prayerCall = call
        call.enqueue(object : Callback<PrayerResponse> {
            override fun onResponse(call: Call<PrayerResponse>, response: Response<PrayerResponse>) {
                val b = _binding ?: return // layar sudah ditutup
                val c = b.prayerCard
                c.progressPrayer.visibility = View.GONE

                val data = response.body()?.data
                val timings = data?.timings
                if (!response.isSuccessful || timings == null) {
                    showPrayerError()
                    return
                }

                c.tvSubuh.text = displayTime(timings.fajr)
                c.tvZuhur.text = displayTime(timings.dhuhr)
                c.tvAsar.text = displayTime(timings.asr)
                c.tvMagrib.text = displayTime(timings.maghrib)
                c.tvIsya.text = displayTime(timings.isha)

                c.tvPrayerDate.text = getString(
                    R.string.prayer_location_date, PRAYER_CITY, data.date?.readable.orEmpty()
                )
                val hijri = data.date?.hijri
                c.tvHijri.text = if (hijri != null) {
                    getString(
                        R.string.hijri_format,
                        hijri.day.orEmpty(), hijri.month?.en.orEmpty(), hijri.year.orEmpty()
                    )
                } else ""

                // Simpan jam salat, lalu pasang alarm kalau pengingat sedang aktif
                val times = mapOf(
                    1 to timings.fajr, 2 to timings.dhuhr, 3 to timings.asr,
                    4 to timings.maghrib, 5 to timings.isha
                ).mapNotNull { (id, value) -> value?.take(5)?.let { id to it } }.toMap()
                ReminderPrefs.saveTimes(appContext, times)
                if (ReminderPrefs.isEnabled(appContext)) {
                    ReminderScheduler.scheduleAll(appContext, times)
                }
                updateNextPrayer()
            }

            override fun onFailure(call: Call<PrayerResponse>, t: Throwable) {
                if (call.isCanceled) return
                val b = _binding ?: return
                b.prayerCard.progressPrayer.visibility = View.GONE
                showPrayerError()
            }
        })
    }

    // API kadang menambah zona waktu di belakang jam (misal "04:52 (WIB)"), ambil 5 karakter pertama
    private fun displayTime(value: String?): String =
        value?.take(5) ?: getString(R.string.time_placeholder)

    private fun showPrayerError() {
        val b = _binding ?: return
        b.prayerCard.tvPrayerError.visibility = View.VISIBLE
        b.prayerCard.btnRetry.visibility = View.VISIBLE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding?.root?.removeCallbacks(ticker)
        prayerCall?.cancel()
        _binding = null
    }
}