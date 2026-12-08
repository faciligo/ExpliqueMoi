package org.famille.expliquemoi.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import org.famille.expliquemoi.R
import org.famille.expliquemoi.data.cache.MotExplique

/** « Mes derniers mots » : un appui rouvre le mot, un glissement le supprime (voir [GlisserPourSupprimer]). */
class MotsAdapter(private val auClic: (MotExplique) -> Unit) : RecyclerView.Adapter<MotsAdapter.Ligne>() {

    private val mots = ArrayList<MotExplique>()

    class Ligne(val texte: TextView) : RecyclerView.ViewHolder(texte)

    fun remplacer(nouveaux: List<MotExplique>) {
        mots.clear()
        mots.addAll(nouveaux)
        notifyDataSetChanged()
    }

    fun retirer(position: Int): MotExplique {
        val m = mots.removeAt(position)
        notifyItemRemoved(position)
        return m
    }

    fun reinserer(position: Int, mot: MotExplique) {
        val p = position.coerceIn(0, mots.size)
        mots.add(p, mot)
        notifyItemInserted(p)
    }

    override fun getItemCount() = mots.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Ligne =
        Ligne(LayoutInflater.from(parent.context).inflate(R.layout.item_mot, parent, false) as TextView)

    override fun onBindViewHolder(ligne: Ligne, position: Int) {
        val m = mots[position]
        ligne.texte.text = m.mot
        ligne.texte.setOnClickListener { auClic(m) }
    }
}

/**
 * Glisser un mot vers la gauche ou la droite fait apparaître une corbeille sur fond rouge ; le
 * mot est supprimé quand on lâche assez loin ([onSupprime] reçoit sa position).
 */
class GlisserPourSupprimer(
    context: Context,
    private val onSupprime: (Int) -> Unit,
) : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {

    private val fond = Paint().apply { color = Color.parseColor("#C62828") }
    private val corbeille = ContextCompat.getDrawable(context, android.R.drawable.ic_menu_delete)!!
        .mutate()
        .also { DrawableCompat.setTint(it, Color.WHITE) }
    private val marge = (24 * context.resources.displayMetrics.density).toInt()

    override fun onMove(r: RecyclerView, v: RecyclerView.ViewHolder, c: RecyclerView.ViewHolder) = false

    override fun onSwiped(v: RecyclerView.ViewHolder, direction: Int) {
        @Suppress("DEPRECATION") v.adapterPosition.takeIf { it != RecyclerView.NO_POSITION }?.let(onSupprime)
    }

    override fun onChildDraw(
        c: Canvas, r: RecyclerView, v: RecyclerView.ViewHolder,
        dX: Float, dY: Float, actionState: Int, isCurrentlyActive: Boolean,
    ) {
        val ligne = v.itemView
        if (dX != 0f) {
            // Le fond rouge occupe la place laissée libre par la ligne qui glisse.
            val gauche = if (dX > 0) ligne.left.toFloat() else ligne.right + dX
            val droite = if (dX > 0) ligne.left + dX else ligne.right.toFloat()
            c.drawRect(gauche, ligne.top.toFloat(), droite, ligne.bottom.toFloat(), fond)

            val taille = corbeille.intrinsicHeight
            val haut = ligne.top + (ligne.height - taille) / 2
            val x = if (dX > 0) ligne.left + marge else ligne.right - marge - corbeille.intrinsicWidth
            // La corbeille n'apparaît que quand il y a la place de la montrer en entier.
            if (kotlin.math.abs(dX) > marge + corbeille.intrinsicWidth) {
                corbeille.setBounds(x, haut, x + corbeille.intrinsicWidth, haut + taille)
                corbeille.draw(c)
            }
        }
        super.onChildDraw(c, r, v, dX, dY, actionState, isCurrentlyActive)
    }
}
