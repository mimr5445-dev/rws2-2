package com.aistudio.rakanstudio.gl

import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class GlMesh(verticesAndNormals: FloatArray, val drawMode: Int = GLES20.GL_TRIANGLES) {
    // Interleaved layout: px, py, pz, nx, ny, nz (6 floats per vertex)
    val vertexCount: Int = verticesAndNormals.size / 6
    val buffer: FloatBuffer = ByteBuffer
        .allocateDirect(verticesAndNormals.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(verticesAndNormals)
            position(0)
        }
}

object GlMeshes {
    val cube: GlMesh by lazy { buildUnitCube() }
    val cylinder: GlMesh by lazy { buildCylinder(16) }
    val cone: GlMesh by lazy { buildCone(16) }
    val sphere: GlMesh by lazy { buildSphere(12, 16) }
    val disc: GlMesh by lazy { buildDisc(24) }
    val gridLines: GlMesh by lazy { buildGridLines(16, 2f) }

    private fun pushVert(out: MutableList<Float>, x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float) {
        out.add(x); out.add(y); out.add(z)
        out.add(nx); out.add(ny); out.add(nz)
    }

    private fun buildUnitCube(): GlMesh {
        // Centered at X/Z=0, Y in [0, 1] so objects rest naturally on Y=0 ground!
        val v = ArrayList<Float>(36 * 6)
        fun quad(
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float,
            x3: Float, y3: Float, z3: Float,
            nx: Float, ny: Float, nz: Float,
        ) {
            pushVert(v, x0, y0, z0, nx, ny, nz)
            pushVert(v, x1, y1, z1, nx, ny, nz)
            pushVert(v, x2, y2, z2, nx, ny, nz)
            pushVert(v, x0, y0, z0, nx, ny, nz)
            pushVert(v, x2, y2, z2, nx, ny, nz)
            pushVert(v, x3, y3, z3, nx, ny, nz)
        }
        val h = 0.5f
        // Front (+Z)
        quad(-h, 0f, h, h, 0f, h, h, 1f, h, -h, 1f, h, 0f, 0f, 1f)
        // Back (-Z)
        quad(h, 0f, -h, -h, 0f, -h, -h, 1f, -h, h, 1f, -h, 0f, 0f, -1f)
        // Left (-X)
        quad(-h, 0f, -h, -h, 0f, h, -h, 1f, h, -h, 1f, -h, -1f, 0f, 0f)
        // Right (+X)
        quad(h, 0f, h, h, 0f, -h, h, 1f, -h, h, 1f, h, 1f, 0f, 0f)
        // Top (+Y)
        quad(-h, 1f, h, h, 1f, h, h, 1f, -h, -h, 1f, -h, 0f, 1f, 0f)
        // Bottom (-Y)
        quad(-h, 0f, -h, h, 0f, -h, h, 0f, h, -h, 0f, h, 0f, -1f, 0f)
        return GlMesh(v.toFloatArray())
    }

    private fun buildCylinder(segs: Int): GlMesh {
        // Radius 0.5, Y in [0, 1]
        val v = ArrayList<Float>()
        val r = 0.5f
        for (i in 0 until segs) {
            val a0 = (i.toFloat() / segs) * (2f * PI.toFloat())
            val a1 = ((i + 1).toFloat() / segs) * (2f * PI.toFloat())
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            // Side
            pushVert(v, c0 * r, 0f, s0 * r, c0, 0f, s0)
            pushVert(v, c1 * r, 0f, s1 * r, c1, 0f, s1)
            pushVert(v, c1 * r, 1f, s1 * r, c1, 0f, s1)
            pushVert(v, c0 * r, 0f, s0 * r, c0, 0f, s0)
            pushVert(v, c1 * r, 1f, s1 * r, c1, 0f, s1)
            pushVert(v, c0 * r, 1f, s0 * r, c0, 0f, s0)
            // Top cap
            pushVert(v, 0f, 1f, 0f, 0f, 1f, 0f)
            pushVert(v, c0 * r, 1f, s0 * r, 0f, 1f, 0f)
            pushVert(v, c1 * r, 1f, s1 * r, 0f, 1f, 0f)
            // Bottom cap
            pushVert(v, 0f, 0f, 0f, 0f, -1f, 0f)
            pushVert(v, c1 * r, 0f, s1 * r, 0f, -1f, 0f)
            pushVert(v, c0 * r, 0f, s0 * r, 0f, -1f, 0f)
        }
        return GlMesh(v.toFloatArray())
    }

    private fun buildCone(segs: Int): GlMesh {
        val v = ArrayList<Float>()
        val r = 0.5f
        for (i in 0 until segs) {
            val a0 = (i.toFloat() / segs) * (2f * PI.toFloat())
            val a1 = ((i + 1).toFloat() / segs) * (2f * PI.toFloat())
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val midC = (c0 + c1) * 0.5f
            val midS = (s0 + s1) * 0.5f
            pushVert(v, c0 * r, 0f, s0 * r, c0 * 0.89f, 0.45f, s0 * 0.89f)
            pushVert(v, c1 * r, 0f, s1 * r, c1 * 0.89f, 0.45f, s1 * 0.89f)
            pushVert(v, 0f, 1f, 0f, midC * 0.89f, 0.45f, midS * 0.89f)
            // Base
            pushVert(v, 0f, 0f, 0f, 0f, -1f, 0f)
            pushVert(v, c1 * r, 0f, s1 * r, 0f, -1f, 0f)
            pushVert(v, c0 * r, 0f, s0 * r, 0f, -1f, 0f)
        }
        return GlMesh(v.toFloatArray())
    }

    private fun buildSphere(stacks: Int, slices: Int): GlMesh {
        // Radius 0.5, centered at (0, 0, 0)
        val v = ArrayList<Float>()
        val r = 0.5f
        for (i in 0 until stacks) {
            val t0 = (i.toFloat() / stacks) * PI.toFloat()
            val t1 = ((i + 1).toFloat() / stacks) * PI.toFloat()
            val y0 = cos(t0); val sr0 = sin(t0)
            val y1 = cos(t1); val sr1 = sin(t1)
            for (j in 0 until slices) {
                val p0 = (j.toFloat() / slices) * (2f * PI.toFloat())
                val p1 = ((j + 1).toFloat() / slices) * (2f * PI.toFloat())
                val x00 = sr0 * cos(p0); val z00 = sr0 * sin(p0)
                val x01 = sr0 * cos(p1); val z01 = sr0 * sin(p1)
                val x10 = sr1 * cos(p0); val z10 = sr1 * sin(p0)
                val x11 = sr1 * cos(p1); val z11 = sr1 * sin(p1)

                pushVert(v, x00 * r, y0 * r, z00 * r, x00, y0, z00)
                pushVert(v, x10 * r, y1 * r, z10 * r, x10, y1, z10)
                pushVert(v, x11 * r, y1 * r, z11 * r, x11, y1, z11)

                pushVert(v, x00 * r, y0 * r, z00 * r, x00, y0, z00)
                pushVert(v, x11 * r, y1 * r, z11 * r, x11, y1, z11)
                pushVert(v, x01 * r, y0 * r, z01 * r, x01, y0, z01)
            }
        }
        return GlMesh(v.toFloatArray())
    }

    private fun buildDisc(segs: Int): GlMesh {
        val v = ArrayList<Float>()
        val r = 0.5f
        for (i in 0 until segs) {
            val a0 = (i.toFloat() / segs) * (2f * PI.toFloat())
            val a1 = ((i + 1).toFloat() / segs) * (2f * PI.toFloat())
            pushVert(v, 0f, 0f, 0f, 0f, 1f, 0f)
            pushVert(v, cos(a0) * r, 0f, sin(a0) * r, 0f, 1f, 0f)
            pushVert(v, cos(a1) * r, 0f, sin(a1) * r, 0f, 1f, 0f)
        }
        return GlMesh(v.toFloatArray())
    }

    private fun buildGridLines(halfExtent: Int, step: Float): GlMesh {
        val v = ArrayList<Float>()
        val e = halfExtent.toFloat()
        var i = -e
        while (i <= e) {
            pushVert(v, i, 0.02f, -e, 0f, 1f, 0f)
            pushVert(v, i, 0.02f, e, 0f, 1f, 0f)
            pushVert(v, -e, 0.02f, i, 0f, 1f, 0f)
            pushVert(v, e, 0.02f, i, 0f, 1f, 0f)
            i += step
        }
        return GlMesh(v.toFloatArray(), GLES20.GL_LINES)
    }
}
