/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common

import android.content.Context
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.ArrayRes
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.recyclerview.widget.RecyclerView
import io.reactivex.disposables.CompositeDisposable
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import javax.inject.Inject
import org.prauga.messages.common.base.QkAdapter
import org.prauga.messages.common.base.QkBindingViewHolder
import org.prauga.messages.common.util.extensions.resolveThemeColor
import org.prauga.messages.databinding.MenuListItemBinding

data class MenuItem(val title: String, val actionId: Int)

class MenuItemAdapter @Inject constructor(private val context: Context) :
    QkAdapter<MenuItem, QkBindingViewHolder<MenuListItemBinding>>() {

    val menuItemClicks: Subject<Int> = PublishSubject.create()

    private val disposables = CompositeDisposable()

    var selectedItem: Int? = null
        set(value) {
            val old = data.map { it.actionId }.indexOfFirst { it == field }
            val new = data.map { it.actionId }.indexOfFirst { it == value }

            field = value

            old.let { notifyItemChanged(it) }
            new.let { notifyItemChanged(it) }
        }

    fun setData(@ArrayRes titles: Int, @ArrayRes values: Int = -1) {
        val valueInts = if (values != -1) context.resources.getIntArray(values) else null

        data =
            context.resources.getStringArray(titles).mapIndexed { index, title ->
                MenuItem(title, valueInts?.getOrNull(index) ?: index)
            }
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): QkBindingViewHolder<MenuListItemBinding> {
        val binding =
            MenuListItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)

        val tint = parent.context.resolveThemeColor(android.R.attr.textColorPrimary)
        binding.check.imageTintList = ColorStateList.valueOf(tint)

        return QkBindingViewHolder(binding).apply {
            binding.root.setOnClickListener {
                val menuItem = getItemOrNull(adapterPosition) ?: return@setOnClickListener
                menuItemClicks.onNext(menuItem.actionId)
            }

            ViewCompat.setAccessibilityDelegate(
                binding.root,
                object : AccessibilityDelegateCompat() {
                    override fun onInitializeAccessibilityNodeInfo(
                        host: View,
                        info: AccessibilityNodeInfoCompat,
                    ) {
                        super.onInitializeAccessibilityNodeInfo(host, info)
                        val menuItem = getItemOrNull(adapterPosition) ?: return
                        info.isCheckable = selectedItem != null
                        info.isChecked = menuItem.actionId == selectedItem
                    }
                },
            )
        }
    }

    override fun onBindViewHolder(holder: QkBindingViewHolder<MenuListItemBinding>, position: Int) {
        val menuItem = getItem(position)

        holder.binding.title.text = menuItem.title
        holder.binding.check.visibility =
            when {
                selectedItem == null -> View.GONE
                menuItem.actionId == selectedItem -> View.VISIBLE
                else -> View.INVISIBLE
            }
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        disposables.clear()
    }
}
