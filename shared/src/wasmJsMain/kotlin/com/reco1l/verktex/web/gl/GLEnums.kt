package com.reco1l.verktex.web.gl

import com.reco1l.verktex.graphics.BlendFactor
import com.reco1l.verktex.graphics.CompareFunction

fun CompareFunction.toGL(): Int = when (this) {
    CompareFunction.Never -> GL.NEVER
    CompareFunction.Less -> GL.LESS
    CompareFunction.LessEqual -> GL.LEQUAL
    CompareFunction.Equal -> GL.EQUAL
    CompareFunction.Greater -> GL.GREATER
    CompareFunction.GreaterEqual -> GL.GEQUAL
    CompareFunction.NotEqual -> GL.NOTEQUAL
    CompareFunction.Always -> GL.ALWAYS
}

fun BlendFactor.toGL(): Int = when (this) {
    BlendFactor.Zero -> GL.ZERO
    BlendFactor.One -> GL.ONE
    BlendFactor.SrcAlpha -> GL.SRC_ALPHA
    BlendFactor.OneMinusSrcAlpha -> GL.ONE_MINUS_SRC_ALPHA
    BlendFactor.DstAlpha -> GL.DST_ALPHA
    BlendFactor.OneMinusDstAlpha -> GL.ONE_MINUS_DST_ALPHA
    BlendFactor.DstColor -> GL.DST_COLOR
    BlendFactor.SrcColor -> GL.SRC_COLOR
    BlendFactor.OneMinusSrcColor -> GL.ONE_MINUS_SRC_COLOR
    BlendFactor.OneMinusDstColor -> GL.ONE_MINUS_DST_COLOR
}
