package com.aom.auroravisualiser.gl

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.GLUtils
import android.opengl.Matrix
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** GLES3 renderer for the separately packed Discovery GLB parts. */
class DiscoveryModel(private val context: Context) {
    private data class Part(
        val name: String, val first: Int, val count: Int, val color: FloatArray,
        val emissive: FloatArray, val pivot: FloatArray, val ring: Boolean, val textured: Boolean
    )
    private var program = 0
    private var vbo = 0
    private var ibo = 0
    private var texture = 0
    private var parts = emptyList<Part>()
    private var ready = false
    private val modelScratch = FloatArray(16)
    private var viewLoc = -1; private var modelLoc = -1; private var camLoc = -1
    private var colorLoc = -1; private var emissiveLoc = -1; private var texturedLoc = -1
    private var samplerLoc = -1; private var timeLoc = -1; private var sporeLoc = -1

    fun init() {
        runCatching {
            val raw = context.assets.open("discovery/discovery.mesh").use { it.readBytes() }
            val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            require(b.int == 0x31435344) { "Invalid Discovery mesh header" } // DSC1
            val vertexCount = b.int
            val indexCount = b.int
            require(vertexCount > 0 && indexCount > 0)
            val vertexBytes = vertexCount * 8 * 4
            val indexBytes = indexCount * 4
            require(b.remaining() == vertexBytes + indexBytes) { "Discovery mesh length mismatch" }
            val vb = ByteBuffer.allocateDirect(vertexBytes).order(ByteOrder.nativeOrder())
            val ib = ByteBuffer.allocateDirect(indexBytes).order(ByteOrder.nativeOrder())
            val vertexData = ByteArray(vertexBytes); b.get(vertexData); vb.put(vertexData).position(0)
            val indexData = ByteArray(indexBytes); b.get(indexData); ib.put(indexData).position(0)
            val json = context.assets.open("discovery/discovery_parts.json").bufferedReader().use { it.readText() }
            val array = JSONObject(json).getJSONArray("parts")
            val parsed = ArrayList<Part>(array.length())
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                fun floats(key: String, n: Int, defaults: FloatArray): FloatArray {
                    val a = o.optJSONArray(key) ?: return defaults
                    return FloatArray(n) { k -> a.optDouble(k, defaults[k].toDouble()).toFloat() }
                }
                parsed += Part(o.getString("name"), o.getInt("firstIndex"), o.getInt("indexCount"),
                    floats("color",4,floatArrayOf(.78f,.82f,.9f,1f)),
                    floats("emissive",3,floatArrayOf(0f,0f,0f)),
                    floats("pivot",3,floatArrayOf(0f,0f,0f)),
                    o.optBoolean("ring",false), o.optBoolean("textured",false))
            }
            parts = parsed
            val ids = IntArray(2)
            GLES30.glGenBuffers(2, ids, 0); vbo=ids[0]; ibo=ids[1]
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER,vbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER,vertexBytes,vb,GLES30.GL_STATIC_DRAW)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER,ibo)
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER,indexBytes,ib,GLES30.GL_STATIC_DRAW)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER,0); GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER,0)
            program = ShaderCompiler.buildProgram(VERTEX, FRAGMENT)
            require(program != 0) { "Discovery shader compilation failed" }
            viewLoc=GLES30.glGetUniformLocation(program,"uViewProj")
            modelLoc=GLES30.glGetUniformLocation(program,"uModel")
            camLoc=GLES30.glGetUniformLocation(program,"uCam")
            colorLoc=GLES30.glGetUniformLocation(program,"uColor")
            emissiveLoc=GLES30.glGetUniformLocation(program,"uEmissive")
            texturedLoc=GLES30.glGetUniformLocation(program,"uTextured")
            samplerLoc=GLES30.glGetUniformLocation(program,"uAtlas")
            timeLoc=GLES30.glGetUniformLocation(program,"uTime")
            sporeLoc=GLES30.glGetUniformLocation(program,"uSpore")
            val bitmap = runCatching { context.assets.open("discovery/discovery_atlas.webp").use { BitmapFactory.decodeStream(it) } }.getOrNull()
            if (bitmap != null) {
                val tex=IntArray(1); GLES30.glGenTextures(1,tex,0); texture=tex[0]
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,texture)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MIN_FILTER,GLES30.GL_LINEAR_MIPMAP_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MAG_FILTER,GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_WRAP_S,GLES30.GL_REPEAT)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_WRAP_T,GLES30.GL_REPEAT)
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D,0,bitmap,0); GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,0); bitmap.recycle()
            }
            ready = true
        }.onFailure { android.util.Log.e("DiscoveryModel","Could not initialise imported Discovery",it) }
    }

    fun draw(viewProj: FloatArray, baseModel: FloatArray, cameraX: Float, cameraY: Float, cameraZ: Float, flowTime: Float, sporeAmount: Float = 0f, shipSpinDegrees: Float = 0f) {
        if (!ready) return
        GLES30.glUseProgram(program)
        GLES30.glUniformMatrix4fv(viewLoc,1,false,viewProj,0)
        GLES30.glUniform3f(camLoc,cameraX,cameraY,cameraZ)
        GLES30.glUniform1f(timeLoc,flowTime)
        GLES30.glUniform1f(sporeLoc,sporeAmount.coerceIn(0f,1f))
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,texture)
        GLES30.glUniform1i(samplerLoc,0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER,vbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER,ibo)
        val stride=32
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0,3,GLES30.GL_FLOAT,false,stride,0)
        GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1,3,GLES30.GL_FLOAT,false,stride,12)
        GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2,2,GLES30.GL_FLOAT,false,stride,24)
        for (part in parts) {
            System.arraycopy(baseModel,0,modelScratch,0,16)
            if (shipSpinDegrees != 0f) {
                Matrix.rotateM(modelScratch,0,shipSpinDegrees,0f,0f,1f)
            }
            if (part.ring) {
                val speed = if (part.name == "Saucer_Ring_Inner") 19f else -11f
                val angle = flowTime * speed
                Matrix.translateM(modelScratch,0,part.pivot[0],part.pivot[1],part.pivot[2])
                Matrix.rotateM(modelScratch,0,angle,0f,1f,0f)
                if (part.name == "Saucer_Ring_Inner" && shipSpinDegrees != 0f) {
                    Matrix.rotateM(modelScratch,0,-shipSpinDegrees,0f,0f,1f)
                }
                Matrix.translateM(modelScratch,0,-part.pivot[0],-part.pivot[1],-part.pivot[2])
            }
            GLES30.glUniformMatrix4fv(modelLoc,1,false,modelScratch,0)
            GLES30.glUniform4fv(colorLoc,1,part.color,0)
            GLES30.glUniform3fv(emissiveLoc,1,part.emissive,0)
            GLES30.glUniform1i(texturedLoc,if(part.textured && texture!=0) 1 else 0)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES,part.count,GLES30.GL_UNSIGNED_INT,part.first*4)
        }
        GLES30.glDisableVertexAttribArray(0); GLES30.glDisableVertexAttribArray(1); GLES30.glDisableVertexAttribArray(2)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER,0); GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER,0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,0)
    }

    companion object {
        private const val VERTEX = """#version 300 es
layout(location=0) in vec3 aPos; layout(location=1) in vec3 aNormal; layout(location=2) in vec2 aUv;
uniform mat4 uViewProj; uniform mat4 uModel;
out vec3 vNormal; out vec3 vWorld; out vec2 vUv;
void main(){ vec4 w=uModel*vec4(aPos,1.0); vWorld=w.xyz; vNormal=normalize(mat3(uModel)*aNormal); vUv=aUv; gl_Position=uViewProj*w; }
"""
        private const val FRAGMENT = """#version 300 es
precision highp float;
in vec3 vNormal; in vec3 vWorld; in vec2 vUv; out vec4 fragColor;
uniform vec3 uCam; uniform vec4 uColor; uniform vec3 uEmissive; uniform int uTextured; uniform sampler2D uAtlas; uniform float uTime; uniform float uSpore;
float hash31(vec3 p){ p=fract(p*0.1031); p+=dot(p,p.yzx+33.33); return fract((p.x+p.y)*p.z); }
void main(){ vec3 albedo=uColor.rgb; if(uTextured==1) albedo*=texture(uAtlas,vUv).rgb;
vec3 n=normalize(vNormal); vec3 l=normalize(vec3(-0.4,0.75,0.55)); vec3 v=normalize(uCam-vWorld);
float diffuse=0.22+0.62*max(dot(n,l),0.0); float spec=pow(max(dot(reflect(-l,n),v),0.0),36.0)*0.12;
float pulse=0.82+0.18*sin(uTime*2.0); vec3 glow=uEmissive*(0.20*pulse);
vec3 c=albedo*diffuse+vec3(spec)+glow;
// Smooth spore-drive energy wash. Geometry remains intact; the whole ship
// fades coherently while a restrained blue-violet field builds around it.
float wave=0.5+0.5*sin(vWorld.y*0.055+vWorld.x*0.021-uTime*3.2);
float sporeGlow=uSpore*(0.12+0.18*wave);
c=mix(c,vec3(0.025,0.16,0.48),uSpore*0.28);
c+=vec3(0.035,0.20,0.62)*sporeGlow;
// Soft highlight roll-off prevents bright hull materials from clipping to white.
c=c/(vec3(1.0)+c*0.28);
fragColor=vec4(c, uColor.a*(1.0-uSpore)); }
"""
    }
}
