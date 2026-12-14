package com.zarifsharker.vecna.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.zarifsharker.vecna.CrashReporter
import com.zarifsharker.vecna.R
import com.zarifsharker.vecna.Settings
import com.zarifsharker.vecna.ui.Setup
import com.zarifsharker.vecna.ui.RoutinesActivity
import com.zarifsharker.vecna.memory.MemoryActivity
import com.zarifsharker.vecna.databinding.FragmentHomeBinding
import com.zarifsharker.vecna.ui.MainActivity
import com.zarifsharker.vecna.ui.AccountActivity
import com.zarifsharker.vecna.brain.ArchiveLink
import com.zarifsharker.vecna.brain.Account
import com.zarifsharker.vecna.service.VecnaService
import com.zarifsharker.vecna.service.VecnaService.Companion.Phase

class HomeFragment : Fragment() {

    private var _ui: FragmentHomeBinding? = null
    private val ui get() = _ui!!
    private lateinit var settings: Settings

    private var cameraUri: Uri? = null

    private var avatarFadedIn = false
    private var breatheAnimator: android.animation.ValueAnimator? = null

    private val galleryLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { openCrop(it) }
    }
    private val cameraLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) cameraUri?.let { openCrop(it) }
    }
    private val cropLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK) refreshAvatar()
    }
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        // Handled per action via callbacks stored below.
        pendingPermissionAction?.invoke(result)
        pendingPermissionAction = null
    }
    private var pendingPermissionAction: ((Map<String, Boolean>) -> Unit)? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _ui = FragmentHomeBinding.inflate(inflater, container, false)
        settings = Settings(requireContext())
        ui.powerButton.setOnClickListener {
            if (VecnaService.running) VecnaService.stop(requireContext()) else startVecna()
            ui.root.postDelayed({ if (_ui != null) refresh() }, 400)
        }
        ui.abortButton.setOnClickListener { if (VecnaService.running) startVecna(VecnaService.ACTION_STOP_TASK) }
        ui.talkButton.setOnClickListener { startVecna(VecnaService.ACTION_LISTEN) }
        ui.routinesButton.setOnClickListener { startActivity(Intent(requireContext(), RoutinesActivity::class.java)) }
        ui.historyButton.setOnClickListener {
            startActivity(Intent(requireContext(), MemoryActivity::class.java).putExtra(MemoryActivity.EXTRA_HISTORY, true))
        }
        ui.sendButton.setOnClickListener { runTypedCommand() }
        ui.commandInput.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_SEND) { runTypedCommand(); true } else false
        }
        ui.crashShare.setOnClickListener {
            val report = CrashReporter.pending(requireContext()) ?: return@setOnClickListener
            startActivity(android.content.Intent.createChooser(
                android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_SUBJECT, "Vecna crash report")
                    .putExtra(android.content.Intent.EXTRA_TEXT, report),
                getString(R.string.crash_share_title),
            ))
            CrashReporter.dismiss(requireContext())
            refresh()
        }
        ui.crashDismiss.setOnClickListener { CrashReporter.dismiss(requireContext()); refresh() }
        ui.modelPill.setOnClickListener { (activity as? MainActivity)?.goTo(R.id.nav_models) }
        ui.setupBanner.setOnClickListener {
            val needsModel = settings.primary() == null
            val needsPermissions = Setup.remaining(requireContext()).any { it.required }
            (activity as? MainActivity)?.goTo(if (needsModel && !needsPermissions) R.id.nav_models else R.id.nav_settings)
        }

        // Profile avatar.
        val avatar = viewOrNull()?.findViewById<View>(R.id.profileAvatar) ?: ui.root.findViewById<View>(R.id.profileAvatar)
        avatar?.setOnClickListener { showProfileChooser() }

        return ui.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        ui.root.findViewById<View>(R.id.profileAvatar)?.setOnClickListener { showProfileChooser() }
        refreshAvatar()
    }

    override fun onResume() {
        super.onResume()
        if (_ui == null) return
        ui.reactor.animate = true
        VecnaService.statusListener = { if (_ui != null) refresh() }
        refresh()
        refreshAvatar()
        startAvatarBreathe()
    }

    override fun onPause() {
        super.onPause()
        VecnaService.statusListener = null
        stopAvatarBreathe()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        stopAvatarBreathe()
        _ui = null
    }

    private fun refresh() {
        val ctx = requireContext()
        ui.wakeExample.text = getString(R.string.wake_example, settings.wakePromptPhrase)
        val running = VecnaService.running
        val phase = if (running) VecnaService.phase else Phase.OFF
        ui.reactor.mode = when (phase) {
            Phase.OFF -> ArcReactorView.Mode.OFF
            Phase.IDLE -> ArcReactorView.Mode.IDLE
            Phase.LISTENING -> ArcReactorView.Mode.LISTENING
            Phase.WORKING -> ArcReactorView.Mode.WORKING
        }
        ui.statusLabel.text = when (phase) {
            Phase.OFF -> getString(R.string.phase_off)
            Phase.IDLE -> getString(R.string.phase_ready)
            Phase.LISTENING -> getString(R.string.phase_listening)
            Phase.WORKING -> getString(R.string.phase_working)
        }
        ui.statusText.text = if (running) VecnaService.status else getString(R.string.home_off_status)
        val last = VecnaService.lastResult
        ui.lastResult.visibility = if (last != null && phase != Phase.WORKING) View.VISIBLE else View.GONE
        ui.lastResult.text = getString(R.string.last_task, last)
        ui.abortButton.visibility = if (phase == Phase.WORKING) View.VISIBLE else View.GONE

        ui.powerButton.text = getString(if (running) R.string.turn_off else R.string.turn_on)
        ui.powerButton.backgroundTintList = ColorStateList.valueOf(ctx.color(if (running) R.color.surface_high else R.color.accent))
        val fg = ctx.color(if (running) R.color.text else R.color.on_accent)
        ui.powerButton.setTextColor(fg)
        ui.powerButton.iconTint = ColorStateList.valueOf(fg)

        ui.crashCard.visibility = if (CrashReporter.pending(ctx) != null) View.VISIBLE else View.GONE

        val primary = settings.primary()
        ui.modelPill.text = primary?.name ?: getString(R.string.add_a_model)

        refreshAccount()

        val missing = Setup.remaining(ctx).filter { it.required }.map { getString(it.title).lowercase() } +
            (if (primary == null) listOf(getString(R.string.setup_needs_model)) else emptyList())
        ui.setupBanner.visibility = if (missing.isEmpty()) View.GONE else View.VISIBLE
        ui.setupBannerText.text = getString(R.string.setup_banner, missing.joinToString(", "))
    }

    private fun refreshAccount() {
        val tv = _ui?.root?.findViewById<TextView>(R.id.accountStatus) ?: return
        val linked = ArchiveLink.isLinked(requireContext())
        if (linked) {
            val email = ArchiveLink.email(requireContext())
            val role = ArchiveLink.role(requireContext())
            tv.text = if (email.isNotBlank()) "$email · $role" else "Signed in"
            tv.setOnClickListener {
                android.app.AlertDialog.Builder(requireContext())
                    .setTitle("Account")
                    .setMessage("Sign out of $email?")
                    .setPositiveButton("Sign out") { _, _ ->
                        Thread { Account.signOut(requireContext()) }.start()
                        refreshAccount()
                        Toast.makeText(requireContext(), "Signed out.", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        } else {
            tv.text = "Connect your account"
            tv.setOnClickListener { startActivity(Intent(requireContext(), AccountActivity::class.java)) }
        }
    }

    private fun viewOrNull(): View? = _ui?.root

    private fun refreshAvatar() {
        val root = _ui?.root ?: return
        val photo = root.findViewById<ImageView>(R.id.profilePhoto) ?: return
        val initial = root.findViewById<TextView>(R.id.profileInitial) ?: return
        val bmp = ProfilePicture.load(requireContext())
        if (bmp != null) {
            photo.setImageBitmap(bmp)
        } else {
            photo.setImageResource(R.drawable.vecna_avatar)
        }
        photo.visibility = View.VISIBLE
        initial.visibility = View.GONE
        if (!avatarFadedIn) {
            avatarFadedIn = true
            photo.alpha = 0f
            photo.animate().alpha(1f).setDuration(600).start()
        }
    }

    private fun startAvatarBreathe() {
        val avatar = _ui?.root?.findViewById<View>(R.id.profileAvatar) ?: return
        if (breatheAnimator != null) return
        breatheAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 3000
            repeatCount = android.animation.ValueAnimator.INFINITE
            repeatMode = android.animation.ValueAnimator.RESTART
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                val s = 1f + 0.03f * kotlin.math.sin(f * 2.0 * kotlin.math.PI).toFloat()
                avatar.scaleX = s
                avatar.scaleY = s
            }
            start()
        }
    }

    private fun stopAvatarBreathe() {
        breatheAnimator?.cancel()
        breatheAnimator = null
        _ui?.root?.findViewById<View>(R.id.profileAvatar)?.let { it.scaleX = 1f; it.scaleY = 1f }
    }

    private fun showProfileChooser() {
        val has = ProfilePicture.hasPhoto(requireContext())
        val items = mutableListOf<String>()
        items.add("Choose from gallery")
        items.add("Take a photo")
        if (has) items.add("Remove photo")
        items.add("Cancel")
        android.app.AlertDialog.Builder(requireContext())
            .setTitle("Profile photo")
            .setItems(items.toTypedArray()) { _, which ->
                when (items[which]) {
                    "Choose from gallery" -> pickFromGallery()
                    "Take a photo" -> takePhoto()
                    "Remove photo" -> {
                        ProfilePicture.remove(requireContext())
                        refreshAvatar()
                        Toast.makeText(requireContext(), "Photo removed.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
    }

    private fun pickFromGallery() {
        val perms = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        if (perms.all { ContextCompat.checkSelfPermission(requireContext(), it) == PackageManager.PERMISSION_GRANTED }) {
            galleryLauncher.launch("image/*")
        } else {
            pendingPermissionAction = { result ->
                if (result.values.all { it }) {
                    galleryLauncher.launch("image/*")
                } else {
                    Toast.makeText(requireContext(), "Permission denied. Cannot open gallery.", Toast.LENGTH_SHORT).show()
                }
            }
            permissionLauncher.launch(perms)
        }
    }

    private fun takePhoto() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            pendingPermissionAction = { result ->
                if (result[Manifest.permission.CAMERA] == true) {
                    launchCamera()
                } else {
                    Toast.makeText(requireContext(), "Camera permission denied.", Toast.LENGTH_SHORT).show()
                }
            }
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
        } else {
            launchCamera()
        }
    }

    private fun launchCamera() {
        val ctx = requireContext()
        val file = java.io.File(ctx.cacheDir, "camera_${System.currentTimeMillis()}.jpg")
        cameraUri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        cameraLauncher.launch(cameraUri!!)
    }

    private fun openCrop(uri: Uri) {
        val intent = Intent(requireContext(), CropActivity::class.java).putExtra(CropActivity.EXTRA_URI, uri.toString())
        cropLauncher.launch(intent)
    }

    private fun runTypedCommand() {
        val task = ui.commandInput.text.toString().trim()
        if (task.isEmpty()) return
        if (startVecna(VecnaService.ACTION_RUN, task)) {
            ui.commandInput.setText("")
            requireActivity().moveTaskToBack(true)
        }
    }

    private fun startVecna(action: String? = null, task: String? = null): Boolean {
        val started = VecnaService.start(requireContext(), action, task)
        if (!started) {
            Toast.makeText(requireContext(), getString(R.string.needs_mic), Toast.LENGTH_LONG).show()
            requireActivity().requestPermissions(Setup.PERMISSIONS, 1)
        }
        return started
    }
}
