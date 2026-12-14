package com.lumi.mmd.engine.fx

import com.lumi.mmd.engine.mesh.EditMesh
import com.lumi.mmd.engine.scene.Scene

/** Freeze the current world-space triangle geometry, including simulation and bone anchors. */
internal fun ScriptMesh.bake(scene: Scene, name: String): EditMesh {
    require(mode == ScriptMesh.MODE_TRIANGLES && indexCount >= 3 && indexCount % 3 == 0) { "需要完整的三角面" }
    update(scene)
    val mesh = EditMesh.createEmpty(name)
    mesh.materials[0] = EditMesh.defaultMaterial(name, color[0], color[1], color[2], color[3])
    val w = world
    for (i in 0 until vertexCount) {
        val x = positions[i*3]
        val y = positions[i*3+1]
        val z = positions[i*3+2]
        fun coord(k: Int) = w[k]*x + w[k+4]*y + w[k+8]*z + w[k+12]
        val a = coord(0)
        val b = coord(1)
        val c = coord(2)
        require(a.isFinite() && b.isFinite() && c.isFinite()) { "顶点坐标无效" }
        mesh.addPoint(a, b, c)
    }
    val tri = IntArray(3)
    val mirror = scale[0]*scale[1]*scale[2] < 0
    for (i in 0 until indexCount step 3) {
        for (k in 0..2) {
            val v = indices[i + if (mirror) 2-k else k]
            require(v in 0 until vertexCount) { "面引用了不存在的顶点" }
            tri[k] = v
        }
        val start = mesh.fStart[mesh.addFace(tri)]
        for (k in 0..2) mesh.setCornerUV(start+k, uvs[2*tri[k]], uvs[2*tri[k]+1])
    }
    mesh.recalcNormals()
    return mesh
}
