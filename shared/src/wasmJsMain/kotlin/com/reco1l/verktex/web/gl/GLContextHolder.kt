package com.reco1l.verktex.web.gl

/**
 * The WebGL context drawn with, set by [WebGLContext] when it's created. There's one canvas and one
 * thread, so the resources reach it from here instead of each holding it.
 */
internal lateinit var gl: WebGL2RenderingContext
