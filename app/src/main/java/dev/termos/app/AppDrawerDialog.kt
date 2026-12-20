package dev.termos.app

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/** Lightweight app drawer: search box + ListView, no AndroidX involved. */
class AppDrawerDialog(
    context: Context,
    private val onPick: (AppIndex.AppEntry) -> Unit
) : Dialog(context) {

    private val items = ArrayList<AppIndex.AppEntry>()
    private lateinit var list: ListView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppIndex.ensureLoaded(context)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0D1117"))
            setPadding(dp(10), dp(10), dp(10), dp(6))
        }

        val title = TextView(context).apply {
            text = "apps"
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(Color.parseColor("#58D68D"))
            textSize = 13f
        }
        root.addView(title)

        val search = EditText(context).apply {
            hint = "search…"
            setHintTextColor(Color.parseColor("#6E7681"))
            setTextColor(Color.parseColor("#E6EDF3"))
            setBackgroundColor(Color.parseColor("#161B22"))
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 14f
            setSingleLine()
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        root.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        list = ListView(context).apply {
            divider = null
            dividerHeight = 0
            adapter = rowAdapter
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(380)))

        items.addAll(AppIndex.search("", 80))
        rowAdapter.notifyDataSetChanged()

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                items.clear()
                items.addAll(AppIndex.search(s?.toString() ?: "", 80))
                rowAdapter.notifyDataSetChanged()
            }
        })

        list.setOnItemClickListener { _, _, position, _ ->
            val e = items.getOrNull(position) ?: return@setOnItemClickListener
            onPick(e)
            dismiss()
        }

        setContentView(root)
        window?.setLayout(
            (context.resources.displayMetrics.widthPixels * 0.92f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()

    private val rowAdapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row: LinearLayout
            val iconView: ImageView
            val labelView: TextView
            if (convertView is LinearLayout && convertView.childCount == 2) {
                row = convertView
                iconView = row.getChildAt(0) as ImageView
                labelView = row.getChildAt(1) as TextView
            } else {
                row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(6), dp(6), dp(6), dp(6))
                }
                iconView = ImageView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
                }
                labelView = TextView(context).apply {
                    setTextColor(Color.parseColor("#E6EDF3"))
                    textSize = 14f
                    typeface = android.graphics.Typeface.MONOSPACE
                    setPadding(dp(12), 0, 0, 0)
                }
                row.addView(iconView)
                row.addView(labelView)
            }
            val e = items[position]
            labelView.text = e.label
            iconView.setImageDrawable(AppIndex.iconFor(context, e.pkg))
            return row
        }
    }
}
