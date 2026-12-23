package com.spark.clone

import android.annotation.TargetApi
import android.content.ComponentName
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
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
import android.widget.FrameLayout

class AppTransition(private val act: LauncherActivity) {
    private val ui = Handler(Looper.getMainLooper())
    private var surface: SurfaceView? = null
    private var hidden: BubbleView? = null
    private var generation = 0
    private val timeout = Runnable { clear() }

    fun handle(intent: Intent): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        val extras = intent.getBundleExtra("gesture_nav_contract_v1") ?: return false
        intent.removeExtra("gesture_nav_contract_v1")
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
