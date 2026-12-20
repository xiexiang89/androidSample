package com.matt.blurTab

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import eightbitlab.com.blurview.BlurTarget
import eightbitlab.com.blurview.SystemBlurView

class SampleAdapter(
    private val items: List<SampleItem>,
    private val blurTarget: BlurTarget,
    private val onClick: (SampleItem) -> Unit
) : RecyclerView.Adapter<SampleAdapter.SampleViewHolder>() {

    class SampleViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.sample_title)
        val description: TextView = view.findViewById(R.id.sample_description)
        val apiNote: TextView = view.findViewById(R.id.sample_api_note)
        val arrow: TextView = view.findViewById(R.id.sample_arrow)
        val blurView: SystemBlurView = view.findViewById(R.id.sample_blur_view)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SampleViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_sample, parent, false)
        return SampleViewHolder(view)
    }

    override fun onBindViewHolder(holder: SampleViewHolder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        holder.description.text = item.description
        holder.apiNote.text = item.apiNote
        holder.arrow.text = "\u203a"
        val blurRadius = 18f
        holder.blurView.setupAdaptiveBlur(
            blurTarget,
            blurRadius,
            SAMPLE_BLUR_OVERLAY_COLOR
        )
        holder.itemView.setOnClickListener { onClick(item) }
    }

    override fun getItemCount(): Int = items.size

    companion object {
        private const val SAMPLE_BLUR_OVERLAY_COLOR = 0xAA242B35.toInt()
    }
}
