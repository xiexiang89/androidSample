package com.matt.blurTab

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide

data class WallpaperItem(
    val imageRes: Int,
    val title: String,
    val location: String,
    var favorite: Boolean = false
)

class WallpaperAdapter(
    private val items: List<WallpaperItem>,
    private val onFavoriteChanged: () -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    class WallpaperViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val image: ImageView = view.findViewById(R.id.wallpaper_image)
        val title: TextView = view.findViewById(R.id.wallpaper_title)
        val location: TextView = view.findViewById(R.id.wallpaper_location)
        val favorite: ImageButton = view.findViewById(R.id.wallpaper_favorite)
    }

    class InputViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val input: EditText = view.findViewById(R.id.list_input)
    }

    override fun getItemViewType(position: Int): Int =
        if (isInputRow(position)) VIEW_TYPE_INPUT else VIEW_TYPE_WALLPAPER

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val layout = if (viewType == VIEW_TYPE_INPUT) {
            R.layout.item_list_input
        } else {
            R.layout.item_wallpaper
        }
        val view = LayoutInflater.from(parent.context).inflate(layout, parent, false)
        return if (viewType == VIEW_TYPE_INPUT) InputViewHolder(view) else WallpaperViewHolder(view)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder !is WallpaperViewHolder) return

        val item = items[if (position < inputPosition) position else position - 1]
//        holder.image.setImageResource(item.imageRes)
        holder.image.contentDescription = item.title
        holder.title.text = item.title
        holder.location.text = item.location
        Glide.with(holder.image)
            .load(item.imageRes)
            .into(holder.image)
        renderFavorite(holder.favorite, item.favorite)

        holder.favorite.setOnClickListener {
            item.favorite = !item.favorite
            renderFavorite(holder.favorite, item.favorite)
            onFavoriteChanged()
        }
    }

    override fun getItemCount(): Int = items.size + 1

    fun isInputRow(position: Int): Boolean = position == inputPosition

    private val inputPosition: Int
        get() = items.size / 2

    private fun renderFavorite(button: ImageButton, favorite: Boolean) {
        button.isSelected = favorite
        button.imageTintList = ColorStateList.valueOf(
            Color.parseColor(if (favorite) "#FF4D67" else "#FFFFFFFF")
        )
        button.contentDescription = button.context.getString(
            if (favorite) R.string.remove_favorite else R.string.add_favorite
        )
    }

    companion object {
        private const val VIEW_TYPE_WALLPAPER = 0
        private const val VIEW_TYPE_INPUT = 1
    }
}
