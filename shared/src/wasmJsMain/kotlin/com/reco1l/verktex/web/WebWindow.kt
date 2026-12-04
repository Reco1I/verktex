package com.reco1l.verktex.web

import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.graphics.Window
import org.w3c.dom.HTMLCanvasElement

/**
 * The canvas the engine draws to, its size being its drawing buffer's in device pixels. The host keeps
 * it up to date with the canvas' size on the page.
 */
class WebWindow(val canvas: HTMLCanvasElement) : Window {

    override var windowWidth = canvas.width

    override var windowHeight = canvas.height

    // The page has no system bars nor cutouts. A phone's browser keeps the page inside its safe area
    // unless the page asks otherwise.
    override var insets = Window.Insets(Vec4.Zero, Vec2.Zero)

    // Browsers don't tell the display's refresh rate. The host measures it from the animation frames.
    override var refreshRate = 60f

    override fun shouldClose() = false

    override fun pollEvents() {
        // The browser delivers events between animation frames.
    }
}
