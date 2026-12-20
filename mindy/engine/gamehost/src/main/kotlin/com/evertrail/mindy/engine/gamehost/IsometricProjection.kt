package com.evertrail.mindy.engine.gamehost

import androidx.compose.ui.geometry.Offset
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Reusable 2.5D Isometric projection helper with smooth yaw rotation for
 * Compose Canvas spatial games (Room Recall 3D, Rotate & Solve 3D, Pack It 3D).
 *
 * World coordinates (x, y, z):
 *  - x, z lie on the horizontal floor plane centered around (0, 0)
 *  - y points vertically upward
 */
object IsometricProjection {
    private const val ISO_TILT_SIN = 0.56f

    fun project(
        x: Float,
        y: Float,
        z: Float,
        yawRad: Float,
        scale: Float,
        origin: Offset,
    ): Offset {
        val c = cos(yawRad)
        val s = sin(yawRad)
        val rx = x * c - z * s
        val rz = x * s + z * c
        val sx = origin.x + rx * scale
        val sy = origin.y + (rz * ISO_TILT_SIN - y) * scale
        return Offset(sx, sy)
    }

    /** Returns the 4 projected corners (TL, TR, BR, BL in local grid space) of floor tile (col, row). */
    fun floorTilePolygon(
        col: Int,
        row: Int,
        gridSize: Int,
        yawRad: Float,
        scale: Float,
        origin: Offset,
        inset: Float = 0.04f,
    ): List<Offset> {
        val half = gridSize / 2f
        val x0 = col - half + inset
        val x1 = col + 1 - half - inset
        val z0 = row - half + inset
        val z1 = row + 1 - half - inset
        return listOf(
            project(x0, 0f, z0, yawRad, scale, origin),
            project(x1, 0f, z0, yawRad, scale, origin),
            project(x1, 0f, z1, yawRad, scale, origin),
            project(x0, 0f, z1, yawRad, scale, origin),
        )
    }

    fun floorTileCenter(
        col: Int,
        row: Int,
        gridSize: Int,
        yawRad: Float,
        scale: Float,
        origin: Offset,
        y: Float = 0f,
    ): Offset {
        val half = gridSize / 2f
        return project(col + 0.5f - half, y, row + 0.5f - half, yawRad, scale, origin)
    }

    /** Finds the nearest floor tile (col, row) matching a screen tap within a sensible radius. */
    fun pickFloorTile(
        tap: Offset,
        gridSize: Int,
        yawRad: Float,
        scale: Float,
        origin: Offset,
    ): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null
        var bestDist = scale * 0.58f
        for (row in 0 until gridSize) {
            for (col in 0 until gridSize) {
                val c = floorTileCenter(col, row, gridSize, yawRad, scale, origin)
                val d = hypot(tap.x - c.x, tap.y - c.y)
                if (d < bestDist) {
                    bestDist = d
                    best = col to row
                }
            }
        }
        return best
    }
}
