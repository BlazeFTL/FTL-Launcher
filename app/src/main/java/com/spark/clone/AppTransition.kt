package com.spark.clone

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.TargetApi
import android.content.ComponentName
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.UserHandle
import android.view.Gravity
import android.view.SurfaceControl
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout

class AppTransition(private val act: LauncherActivity) {
    private val ui = Handler(Looper.getMainLooper())
    private var surface: SurfaceView? = null
    private var hidden: BubbleView? = null
    private var generation = 0
    private val timeout = Runnable { clear() }
    private var last: ComponentName? = null
    private var away = false
    private var flight: ValueAnimator? = null
    private var flyer: Drawable? = null

    val returning: Boolean get() = away && last != null

    fun launched(cn: ComponentName) {
        last = cn
        away = false
    }

    fun stopped() {
        away = last != null
        clear()
    }

    fun resumed() {
        if (!returning) return
        val cn = last ?: return
        last = null
        away = false
        act.root.post { fly(cn) }
    }

    fun handle(intent: Intent): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        val extras = intent.getBundleExtra("gesture_nav_contract_v1") ?: return false
        intent.removeExtra("gesture_nav_contract_v1")
        last = null
        away = false
        try {
            show(extras)
        } catch (e: Exception) {
            clear()
        }
        return true
    }

    fun clear() {
        generation++
        ui.removeCallbacks(timeout)
        flight?.let {
            flight = null
            it.removeAllListeners()
            it.cancel()
        }
        flyer?.let {
            act.root.overlay.remove(it)
            it.alpha = 255
            flyer = null
            home().forEach { v ->
                v.alpha = 1f
                v.setLayerType(View.LAYER_TYPE_NONE, null)
            }
        }
        hidden?.iconHidden = false
        hidden = null
        surface?.let { act.root.removeView(it) }
        surface = null
    }

    @TargetApi(30)
    @Suppress("DEPRECATION")
    private fun show(extras: Bundle) {
        val cn = extras.getParcelable<ComponentName>(Intent.EXTRA_COMPONENT_NAME) ?: return
        val user = extras.getParcelable<UserHandle>(Intent.EXTRA_USER)
        val callback = extras.getParcelable<Message>("android.intent.extra.REMOTE_CALLBACK") ?: return
        if (callback.replyTo == null || user != Process.myUserHandle()) return
        clear()
        val view = find(cn) ?: return
        val icon = view.icon ?: return
        if (!view.isAttachedToWindow || view.width == 0) return
        val r = view.iconRect()
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        r.offset(loc[0], loc[1])
        val target = RectF(r)
        val gen = generation
        reply(callback, target, null, gen)
        val sv = SurfaceView(act)
        sv.setZOrderOnTop(true)
        sv.holder.setFormat(PixelFormat.TRANSLUCENT)
        sv.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {}

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                if (gen != generation) return
                val c = holder.lockHardwareCanvas() ?: return
                c.drawColor(0, PorterDuff.Mode.CLEAR)
                val old = Rect(icon.bounds)
                icon.alpha = 255
                icon.setBounds(0, 0, width, height)
                icon.draw(c)
                icon.bounds = old
                holder.unlockCanvasAndPost(c)
                view.iconHidden = true
                hidden = view
                reply(callback, target, sv.surfaceControl, gen)
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {}
        })
        val origin = IntArray(2)
        act.root.getLocationOnScreen(origin)
        val lp = FrameLayout.LayoutParams(r.width(), r.height(), Gravity.TOP or Gravity.LEFT)
        lp.leftMargin = r.left - origin[0]
        lp.topMargin = r.top - origin[1]
        act.root.addView(sv, lp)
        surface = sv
        ui.postDelayed(timeout, 1200)
    }

    private fun home(): List<View> = listOf(act.workspace, act.hotseat, act.quickspace)

    private fun fly(cn: ComponentName) {
        clear()
        val view = find(cn) ?: return
        val icon = view.icon ?: return
        if (!view.isAttachedToWindow || view.width == 0) return
        val end = view.iconRect()
        val loc = IntArray(2)
        val origin = IntArray(2)
        view.getLocationOnScreen(loc)
        act.root.getLocationOnScreen(origin)
        end.offset(loc[0] - origin[0], loc[1] - origin[1])
        val d = icon.constantState?.newDrawable()?.mutate() ?: icon
        val size = act.root.width * 0.45f
        val startX = act.root.width / 2f
        val startY = act.root.height * 0.62f
        fun frame(t: Float) {
            val half = (size + (end.width() - size) * t) / 2f
            val x = startX + (end.exactCenterX() - startX) * t
            val y = startY + (end.exactCenterY() - startY) * t
            d.alpha = (90 + 165 * t).toInt()
            d.setBounds((x - half).toInt(), (y - half).toInt(), (x + half).toInt(), (y + half).toInt())
            home().forEach { it.alpha = 0.3f + 0.7f * t }
            act.root.invalidate()
        }
        view.iconHidden = true
        hidden = view
        flyer = d
        home().forEach { it.setLayerType(View.LAYER_TYPE_HARDWARE, null) }
        frame(0f)
        act.root.overlay.add(d)
        flight = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 280
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { frame(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    clear()
                }
            })
            start()
        }
    }

    private fun find(cn: ComponentName): BubbleView? {
        val views = listOfNotNull(act.hotseat, act.workspace.pages.getOrNull(act.workspace.page))
            .flatMap { l -> (0 until l.childCount).mapNotNull { l.getChildAt(it) as? BubbleView } }
        fun match(test: (ComponentName) -> Boolean): BubbleView? =
            views.firstOrNull { (it.tag as? Item)?.cn?.let(test) == true }
                ?: views.firstOrNull { v ->
                    val item = v.tag as? Item
                    item != null && item.type == Item.FOLDER && Model.folderKids(item.id).any { k -> k.cn?.let(test) == true }
                }
        return match { it == cn } ?: match { it.packageName == cn.packageName }
    }

    private fun reply(callback: Message, position: RectF, control: SurfaceControl?, gen: Int) {
        val done = Message.obtain()
        done.replyTo = Messenger(Handler(Looper.getMainLooper()) {
            if (gen == generation) clear()
            true
        })
        val data = Bundle()
        data.putParcelable("gesture_nav_contract_icon_position", position)
        data.putParcelable("gesture_nav_contract_surface_control", control)
        data.putParcelable("gesture_nav_contract_finish_callback", done)
        val msg = Message.obtain()
        msg.copyFrom(callback)
        msg.data = data
        try {
            callback.replyTo.send(msg)
        } catch (e: Exception) {
        }
    }
}
