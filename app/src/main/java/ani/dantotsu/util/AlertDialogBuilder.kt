package ani.dantotsu.util

import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Build
import android.view.WindowManager
import android.view.View
import ani.dantotsu.R

class AlertDialogBuilder(private val context: Context) {
    private var title: String? = null
    private var message: String? = null
    private var posButtonTitle: String? = null
    private var negButtonTitle: String? = null
    private var neutralButtonTitle: String? = null
    private var onPositiveButtonClick: (() -> Unit)? = null
    private var onNegativeButtonClick: (() -> Unit)? = null
    private var onNeutralButtonClick: (() -> Unit)? = null
    private var items: Array<String>? = null
    private var checkedItems: BooleanArray? = null
    private var onItemsSelected: ((BooleanArray) -> Unit)? = null
    private var selectedItemIndex: Int = -1
    private var onItemSelected: ((Int) -> Unit)? = null
    private var customView: View? = null
    private var onShow: (() -> Unit)? = null
    private var attach: ((dialog: AlertDialog) -> Unit)? = null
    private var onDismiss: (() -> Unit)? = null
    private var onCancel: (() -> Unit)? = null
    private var cancelable: Boolean = true
    private var dismissOnSelect: Boolean = true
    private var softInputVisible: Boolean = false
    fun setCancelable(cancelable: Boolean): AlertDialogBuilder {
        this.cancelable = cancelable
        return this
    }

    fun setSoftInputVisible(visible: Boolean = true): AlertDialogBuilder {
        this.softInputVisible = visible
        return this
    }

    fun setOnShowListener(onShow: () -> Unit): AlertDialogBuilder {
        this.onShow = onShow
        return this
    }

    fun setOnCancelListener(onCancel: () -> Unit): AlertDialogBuilder {
        this.onCancel = onCancel
        return this
    }

    fun setTitle(title: String?): AlertDialogBuilder {
        this.title = title
        return this
    }

    fun setTitle(int: Int, formatArgs: Int? = null): AlertDialogBuilder {
        this.title = context.getString(int, formatArgs)
        return this
    }

    fun setMessage(message: String?): AlertDialogBuilder {
        this.message = message
        return this
    }

    fun setMessage(stringInt: Int, vararg formatArgs: Any): AlertDialogBuilder {
        this.message = context.getString(stringInt, *formatArgs)
        return this
    }

    fun setCustomView(view: View): AlertDialogBuilder {
        this.customView = view
        return this
    }

    fun setCustomView(layoutResId: Int): AlertDialogBuilder {
        this.customView = View.inflate(context, layoutResId, null)
        return this
    }

    fun setPosButton(title: String?, onClick: (() -> Unit)? = null): AlertDialogBuilder {
        this.posButtonTitle = title
        this.onPositiveButtonClick = onClick
        return this
    }

    fun setPosButton(
        int: Int,
        formatArgs: Int? = null,
        onClick: (() -> Unit)? = null
    ): AlertDialogBuilder {
        this.posButtonTitle = context.getString(int, formatArgs)
        this.onPositiveButtonClick = onClick
        return this
    }

    fun setNegButton(title: String?, onClick: (() -> Unit)? = null): AlertDialogBuilder {
        this.negButtonTitle = title
        this.onNegativeButtonClick = onClick
        return this
    }

    fun setNegButton(
        int: Int,
        formatArgs: Int? = null,
        onClick: (() -> Unit)? = null
    ): AlertDialogBuilder {
        this.negButtonTitle = context.getString(int, formatArgs)
        this.onNegativeButtonClick = onClick
        return this
    }

    fun setNeutralButton(title: String?, onClick: (() -> Unit)? = null): AlertDialogBuilder {
        this.neutralButtonTitle = title
        this.onNeutralButtonClick = onClick
        return this
    }

    fun setNeutralButton(
        int: Int,
        formatArgs: Int? = null,
        onClick: (() -> Unit)? = null
    ): AlertDialogBuilder {
        this.neutralButtonTitle = context.getString(int, formatArgs)
        this.onNeutralButtonClick = onClick
        return this
    }

    fun attach(attach: ((dialog: AlertDialog) -> Unit)?): AlertDialogBuilder {
        this.attach = attach
        return this
    }

    fun onDismiss(onDismiss: (() -> Unit)? = null): AlertDialogBuilder {
        this.onDismiss = onDismiss
        return this
    }

    fun singleChoiceItems(
        items: Array<String>,
        selectedItemIndex: Int = -1,
        dismissOnSelect: Boolean = true,
        onItemSelected: (Int) -> Unit,

    ): AlertDialogBuilder {
        this.items = items
        this.selectedItemIndex = selectedItemIndex
        this.onItemSelected = onItemSelected
        this.dismissOnSelect = dismissOnSelect
        return this
    }

    fun multiChoiceItems(
        items: Array<String>,
        checkedItems: BooleanArray? = null,
        onItemsSelected: (BooleanArray) -> Unit
    ): AlertDialogBuilder {
        this.items = items
        this.checkedItems = checkedItems ?: BooleanArray(items.size) { false }
        this.onItemsSelected = onItemsSelected
        return this
    }

    fun show() {
        if (context is Activity && context.isFinishing) return // Ensure context is valid

        val builder = AlertDialog.Builder(context, R.style.MyPopup)
        if (title != null) builder.setTitle(title)
        if (message != null) builder.setMessage(message)
        if (customView != null) builder.setView(customView)
        applyListItems(builder)
        applyButtons(builder)
        if (onCancel != null) builder.setOnCancelListener { onCancel?.invoke() }
        builder.setCancelable(cancelable)

        val dialog = builder.create()
        configureDialogWindow(dialog)
        attach?.invoke(dialog)
        dialog.setOnDismissListener { onDismiss?.invoke() }
        dialog.setOnShowListener { onShow?.invoke() }
        dialog.show()
    }

    private fun applyListItems(builder: AlertDialog.Builder) {
        val listItems = items ?: return
        if (onItemSelected != null) {
            builder.setSingleChoiceItems(listItems, selectedItemIndex) { dialog, which ->
                selectedItemIndex = which
                onItemSelected?.invoke(which)
                if (dismissOnSelect) dialog.dismiss()
            }
        } else if (checkedItems != null && onItemsSelected != null) {
            builder.setMultiChoiceItems(listItems, checkedItems) { _, which, isChecked ->
                checkedItems?.set(which, isChecked)
                onItemsSelected?.invoke(checkedItems!!)
            }
        }
    }

    private fun applyButtons(builder: AlertDialog.Builder) {
        posButtonTitle?.let {
            builder.setPositiveButton(it) { dialog, _ ->
                onPositiveButtonClick?.invoke()
                dialog.dismiss()
            }
        }
        negButtonTitle?.let {
            builder.setNegativeButton(it) { dialog, _ ->
                onNegativeButtonClick?.invoke()
                dialog.dismiss()
            }
        }
        neutralButtonTitle?.let {
            builder.setNeutralButton(it) { dialog, _ ->
                onNeutralButtonClick?.invoke()
                dialog.dismiss()
            }
        }
    }

    private fun configureDialogWindow(dialog: AlertDialog) {
        // A Compose view inside the dialog resolves its recomposer from the window's root view, so the
        // host activity's owners go on the dialog window itself.
        (context.findHostActivity() as? androidx.activity.ComponentActivity)?.let { host ->
            dialog.window?.decorView?.let { decor ->
                decor.setViewTreeLifecycleOwner(host)
                decor.setViewTreeSavedStateRegistryOwner(host)
                decor.setViewTreeViewModelStoreOwner(host)
            }
        }
        dialog.window?.apply {
            setDimAmount(0.5f)
            attributes.windowAnimations = android.R.style.Animation_Dialog
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val params = attributes
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                params.setBlurBehindRadius(20)
                attributes = params
            }
            if (softInputVisible) {
                setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
            }
        }
    }
}

fun Context.customAlertDialog(): AlertDialogBuilder {
    return AlertDialogBuilder(this)
}

private tailrec fun android.content.Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
