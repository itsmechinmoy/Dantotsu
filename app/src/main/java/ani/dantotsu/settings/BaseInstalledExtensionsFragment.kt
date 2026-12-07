package ani.dantotsu.settings

import android.app.NotificationManager
import android.content.Context
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputLayout
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.extension.InstallStep
import eu.kanade.tachiyomi.extension.model.ExtensionLoadError
import eu.kanade.tachiyomi.util.system.copyToClipboard
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import rx.Observable
import rx.android.schedulers.AndroidSchedulers
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

open class BaseInstalledExtensionsFragment : Fragment() {

    fun changeExtensionsUIVisibility(show: Boolean, titleName: String? = null) {
        val extActivity = activity as? ExtensionsActivity
        if (extActivity != null && !extActivity.isFinishing && !extActivity.isDestroyed) {
            extActivity.findViewById<ViewPager2>(R.id.viewPager)?.isVisible = show
            extActivity.findViewById<TabLayout>(R.id.tabLayout)?.isVisible = show
            extActivity.findViewById<TextInputLayout>(R.id.searchView)?.isVisible = show
            extActivity.findViewById<ImageView>(R.id.languageselect)?.isVisible = show
            extActivity.findViewById<TextView>(R.id.extensions)?.text =
                if (show) extActivity.getString(R.string.extensions) else titleName ?: ""
            extActivity.findViewById<FrameLayout>(R.id.fragmentExtensionsContainer)?.isGone = show
        }
    }

    fun <T> setupExtensionsRecyclerView(
        recyclerView: RecyclerView,
        adapter: ListAdapter<T, *>,
        updatePref: () -> Unit
    ) {
        recyclerView.layoutManager = SafeLinearLayoutManager(requireContext())
        recyclerView.adapter = adapter
        setupExtensionsDragAndDrop(
            recyclerView,
            onMoveItem = { fromPosition, toPosition ->
                val newList = adapter.currentList.toMutableList().apply {
                    add(toPosition, removeAt(fromPosition))
                }
                adapter.submitList(newList)
            },
            onClearView = updatePref
        )
    }

    fun setupExtensionsDragAndDrop(
        recyclerView: RecyclerView,
        onMoveItem: (Int, Int) -> Unit,
        onClearView: () -> Unit
    ) {
        val callback = object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0
        ) {
            override fun onMove(
                rv: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val fromPosition = viewHolder.absoluteAdapterPosition
                val toPosition = target.absoluteAdapterPosition
                onMoveItem(fromPosition, toPosition)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
                    viewHolder?.itemView?.elevation = 8f
                    viewHolder?.itemView?.translationZ = 8f
                }
            }

            override fun clearView(rv: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(rv, viewHolder)
                onClearView()
                viewHolder.itemView.elevation = 0f
                viewHolder.itemView.translationZ = 0f
            }
        }
        ItemTouchHelper(callback).attachToRecyclerView(recyclerView)
    }

    fun subscribeExtensionUpdate(
        context: Context,
        observable: Observable<InstallStep>,
        completeIcon: Int = R.drawable.ic_circle_check
    ) {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        observable.observeOn(AndroidSchedulers.mainThread())
            .subscribe(
                { installStep ->
                    val builder = NotificationCompat.Builder(
                        context,
                        Notifications.CHANNEL_DOWNLOADER_PROGRESS
                    )
                        .setSmallIcon(R.drawable.ic_round_sync_24)
                        .setContentTitle("Updating extension")
                        .setContentText("Step: $installStep")
                        .setPriority(NotificationCompat.PRIORITY_LOW)
                    notificationManager.notify(1, builder.build())
                },
                { error ->
                    Injekt.get<CrashlyticsInterface>().logException(error)
                    Logger.log(error)
                    val builder = NotificationCompat.Builder(
                        context,
                        Notifications.CHANNEL_DOWNLOADER_ERROR
                    )
                        .setSmallIcon(R.drawable.ic_round_info_24)
                        .setContentTitle("Update failed: ${error.message}")
                        .setContentText("Error: ${error.message}")
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                    notificationManager.notify(1, builder.build())
                    snackString("Update failed: ${error.message}")
                },
                {
                    val builder = NotificationCompat.Builder(
                        context,
                        Notifications.CHANNEL_DOWNLOADER_PROGRESS
                    )
                        .setSmallIcon(completeIcon)
                        .setContentTitle("Update complete")
                        .setContentText("The extension has been successfully updated.")
                        .setPriority(NotificationCompat.PRIORITY_LOW)
                    notificationManager.notify(1, builder.build())
                    snackString("Extension updated")
                }
            )
    }

    fun <T> showConfigurableSourceSelection(
        context: Context,
        allSettings: List<T>,
        getLangName: (T) -> String,
        openPrefFragment: (T) -> Unit,
        onDismissCancel: () -> Unit
    ) {
        if (allSettings.size > 1) {
            val names = allSettings.map { getLangName(it) }.toTypedArray()
            var itemSelected = false
            context.customAlertDialog().apply {
                setTitle("Select a Source")
                singleChoiceItems(names, 0) { which ->
                    itemSelected = true
                    openPrefFragment(allSettings[which])
                }
                onDismiss {
                    if (!itemSelected) {
                        onDismissCancel()
                    }
                }
                show()
            }
        } else {
            openPrefFragment(allSettings[0])
        }
    }

    fun observeFailedExtensions(
        banner: TextView,
        failedFlow: StateFlow<List<ExtensionLoadError>>,
        onUninstall: (String) -> Unit
    ) {
        viewLifecycleOwner.lifecycleScope.launch {
            failedFlow.collect { failed ->
                if (failed.isEmpty()) {
                    banner.isVisible = false
                    banner.setOnClickListener(null)
                } else {
                    banner.text = getString(R.string.failed_extensions_banner, failed.size)
                    banner.isVisible = true
                    banner.setOnClickListener {
                        showFailedExtensionsDialog(failed, onUninstall)
                    }
                }
            }
        }
    }

    private fun showFailedExtensionsDialog(
        failed: List<ExtensionLoadError>,
        onUninstall: (String) -> Unit
    ) {
        val ctx = context ?: return
        if (failed.size == 1) {
            showExtensionFailureDetailDialog(ctx, failed.first(), onUninstall)
            return
        }
        val items = failed.map { "${it.name} — ${it.reason.label}" }.toTypedArray()
        ctx.customAlertDialog().apply {
            setTitle(getString(R.string.failed_extensions_title))
            singleChoiceItems(items, -1) { which ->
                failed.getOrNull(which)?.let {
                    showExtensionFailureDetailDialog(ctx, it, onUninstall)
                }
            }
            setNegButton(getString(R.string.close))
            show()
        }
    }

    private fun showExtensionFailureDetailDialog(
        context: Context,
        error: ExtensionLoadError,
        onUninstall: (String) -> Unit
    ) {
        val reportText = Logger.formatExtensionFailure(error)
        val density = context.resources.displayMetrics.density
        val pad = (16 * density).toInt()

        val messageView = TextView(context).apply {
            text = reportText
            textSize = 12f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(pad, (8 * density).toInt(), pad, pad)
        }
        val scrollView = android.widget.ScrollView(context).apply {
            addView(messageView)
        }

        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setTitle("${error.name} (${error.reason.label})")
            .setView(scrollView)
            .setPositiveButton(R.string.copy_stacktrace) { _, _ ->
                context.copyToClipboard(
                    error.pkgName.ifBlank { error.name },
                    error.stackTrace ?: reportText
                )
            }
            .setNeutralButton(R.string.export_crash_logs) { _, _ ->
                Logger.dumpCrashLogs(context)
            }
            .apply {
                if (error.pkgName.isNotBlank()) {
                    setNegativeButton(R.string.delete) { _, _ ->
                        onUninstall(error.pkgName)
                    }
                } else {
                    setNegativeButton(R.string.close, null)
                }
            }
            .create()
        dialog.show()
    }
}
