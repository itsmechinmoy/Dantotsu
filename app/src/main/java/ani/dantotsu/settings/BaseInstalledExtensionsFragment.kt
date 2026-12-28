package ani.dantotsu.settings

import androidx.compose.runtime.mutableStateListOf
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

interface ExtensionsPrefHost {
    fun setPrefFragmentShown(shown: Boolean, titleName: String? = null)
}

open class BaseInstalledExtensionsFragment : Fragment() {

    /** Packages whose update is running: their rows spin and ignore further taps. */
    protected val updating = mutableStateListOf<String>()

    protected fun update(pkgName: String, start: () -> Observable<InstallStep>) {
        if (pkgName in updating) return
        updating.add(pkgName)
        subscribeExtensionUpdate(requireContext(), start()) { updating.remove(pkgName) }
    }

    fun changeExtensionsUIVisibility(show: Boolean, titleName: String? = null) {
        val host = (parentFragment as? ExtensionsPrefHost) ?: (activity as? ExtensionsPrefHost)
        val act = activity
        if (host != null && act != null && !act.isFinishing && !act.isDestroyed) {
            host.setPrefFragmentShown(!show, titleName)
        }
    }

    fun <T> setupExtensionsRecyclerView(
        recyclerView: RecyclerView,
        adapter: ListAdapter<T, *>,
        onReordered: (moved: T, displayed: List<T>) -> Unit
    ) {
        recyclerView.layoutManager = SafeLinearLayoutManager(requireContext())
        recyclerView.adapter = adapter
        var reordered: Pair<T, List<T>>? = null
        setupExtensionsDragAndDrop(
            recyclerView,
            onMoveItem = { fromPosition, toPosition ->
                val newList = adapter.currentList.toMutableList().apply {
                    add(toPosition, removeAt(fromPosition))
                }
                reordered = newList[toPosition] to newList
                adapter.submitList(newList)
            },
            onClearView = {
                reordered?.let { (moved, displayed) -> onReordered(moved, displayed) }
                reordered = null
            }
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
        onFinished: () -> Unit = {},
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
                    onFinished()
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
                    onFinished()
                    val builder = NotificationCompat.Builder(
                        context,
                        Notifications.CHANNEL_DOWNLOADER_PROGRESS
                    )
                        .setSmallIcon(R.drawable.ic_circle_check)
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
        banner: ExtensionListView,
        failedFlow: StateFlow<List<ExtensionLoadError>>,
        onUninstall: (String) -> Unit
    ) {
        viewLifecycleOwner.lifecycleScope.launch {
            failedFlow.collect { failed ->
                if (failed.isEmpty()) {
                    banner.setBanner(null, null)
                } else {
                    banner.setBanner(getString(R.string.failed_extensions_banner, failed.size)) {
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
