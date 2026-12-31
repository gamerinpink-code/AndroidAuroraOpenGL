package com.aom.auroravisualiser.gl

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.GLUtils
import android.opengl.Matrix
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

/** GLES3 renderer for the separately packed Discovery GLB parts. */
class DiscoveryModel(private val context: Context) {
    private data class Part(
        val name: String, val first: Int, val count: Int, val color: FloatArray,
        val emissive: FloatArray, val metallic: Float, val roughness: Float, val pivot: FloatArray, val ring: Boolean, val innerRing: Boolean, val textured: Boolean, val textureIndex: Int
    )
    private var program = 0
    private var vbo = 0
    private var ibo = 0
    private var textures = IntArray(0)
    private var sporeProgram = 0
    private var sporeVbo = 0
    private val sporeCount = 420
    private var sporeViewLoc = -1
    private var sporeModelLoc = -1
    private var sporeTimeLoc = -1
    private var sporeAmountLoc = -1
    private var parts = emptyList<Part>()
    private var ready = false
    private val modelScratch = FloatArray(16)
    private var viewLoc = -1; private var modelLoc = -1; private var camLoc = -1
    private var colorLoc = -1; private var emissiveLoc = -1; private var texturedLoc = -1
    private var metallicLoc = -1; private var roughnessLoc = -1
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
                    o.optDouble("metallic",0.18).toFloat().coerceIn(0f,1f),
                    o.optDouble("roughness",0.62).toFloat().coerceIn(0.04f,1f),
                    floats("pivot",3,floatArrayOf(0f,0f,0f)),
                    o.optBoolean("ring",false), o.optBoolean("innerRing",o.getString("name").contains("Ring_Inner",true)), o.optBoolean("textured",false), o.optInt("textureIndex",-1))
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
            metallicLoc=GLES30.glGetUniformLocation(program,"uMetallic")
            roughnessLoc=GLES30.glGetUniformLocation(program,"uRoughness")
            samplerLoc=GLES30.glGetUniformLocation(program,"uAtlas")
            timeLoc=GLES30.glGetUniformLocation(program,"uTime")
            sporeLoc=GLES30.glGetUniformLocation(program,"uSpore")
            val textureCount = JSONObject(json).optInt("textureCount",0).coerceIn(0,32)
            textures = IntArray(textureCount)
            if (textureCount > 0) GLES30.glGenTextures(textureCount,textures,0)
            for (textureIndex in 0 until textureCount) {
                val bitmap = runCatching {
                    context.assets.open("discovery/discovery_tex_%02d.webp".format(textureIndex)).use { BitmapFactory.decodeStream(it) }
                }.getOrNull() ?: continue
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,textures[textureIndex])
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MIN_FILTER,GLES30.GL_LINEAR_MIPMAP_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MAG_FILTER,GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_WRAP_S,GLES30.GL_REPEAT)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_WRAP_T,GLES30.GL_REPEAT)
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D,0,bitmap,0)
                GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,0)
                bitmap.recycle()
            }
            sporeProgram = ShaderCompiler.buildProgram(SPORE_VERTEX, SPORE_FRAGMENT)
            require(sporeProgram != 0) { "Discovery spore shader compilation failed" }
            sporeViewLoc = GLES30.glGetUniformLocation(sporeProgram, "uViewProj")
            sporeModelLoc = GLES30.glGetUniformLocation(sporeProgram, "uModel")
            sporeTimeLoc = GLES30.glGetUniformLocation(sporeProgram, "uTime")
            sporeAmountLoc = GLES30.glGetUniformLocation(sporeProgram, "uSpore")
            val random = Random(1031)
            val particles = ByteBuffer.allocateDirect(sporeCount * 7 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            repeat(sporeCount) {
                val angle = random.nextFloat() * (Math.PI.toFloat() * 2f)
                val radial = 145f + random.nextFloat() * 155f
                val z = (random.nextFloat() - 0.5f) * 820f
                particles.put(kotlin.math.cos(angle) * radial)
                particles.put(kotlin.math.sin(angle) * (85f + random.nextFloat() * 95f))
                particles.put(z)
                repeat(4) { particles.put(random.nextFloat()) }
            }
            particles.position(0)
            val particleIds = IntArray(1)
            GLES30.glGenBuffers(1, particleIds, 0); sporeVbo = particleIds[0]
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, sporeVbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, sporeCount * 7 * 4, particles, GLES30.GL_STATIC_DRAW)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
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
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glUniform1i(samplerLoc,0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER,vbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER,ibo)
        val stride=32
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0,3,GLES30.GL_FLOAT,false,stride,0)
        GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1,3,GLES30.GL_FLOAT,false,stride,12)
        GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2,2,GLES30.GL_FLOAT,false,stride,24)
        for (part in parts) {
            System.arraycopy(baseModel,0,modelScratch,0,16)
            val isInnerRing = part.innerRing
            // Hull and outer ring spin around the longitudinal Z axis.
            // Hold the inner saucer ring still for the duration of the spore manoeuvre.
            if (shipSpinDegrees != 0f && !isInnerRing) {
                Matrix.rotateM(modelScratch,0,shipSpinDegrees,0f,0f,1f)
            }
            if (part.ring) {
                val angle = flowTime * when {
                    part.name.contains("Spore_Ring_Channels",ignoreCase=true) -> 31f
                    isInnerRing -> 19f
                    else -> -11f
                }
                Matrix.translateM(modelScratch,0,part.pivot[0],part.pivot[1],part.pivot[2])
                Matrix.rotateM(modelScratch,0,angle,0f,1f,0f)
                Matrix.translateM(modelScratch,0,-part.pivot[0],-part.pivot[1],-part.pivot[2])
            }
            GLES30.glUniformMatrix4fv(modelLoc,1,false,modelScratch,0)
            GLES30.glUniform4fv(colorLoc,1,part.color,0)
            GLES30.glUniform3fv(emissiveLoc,1,part.emissive,0)
            GLES30.glUniform1f(metallicLoc,part.metallic)
            GLES30.glUniform1f(roughnessLoc,part.roughness)
            val partTexture = part.textureIndex.takeIf { it >= 0 && it < textures.size }?.let { textures[it] } ?: 0
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,partTexture)
            GLES30.glUniform1i(texturedLoc,if(part.textured && partTexture!=0) 1 else 0)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES,part.count,GLES30.GL_UNSIGNED_INT,part.first*4)
        }
        GLES30.glDisableVertexAttribArray(0); GLES30.glDisableVertexAttribArray(1); GLES30.glDisableVertexAttribArray(2)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER,0); GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER,0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,0)
        if (sporeAmount > 0.015f && sporeProgram != 0 && sporeVbo != 0) {
            GLES30.glUseProgram(sporeProgram)
            GLES30.glUniformMatrix4fv(sporeViewLoc,1,false,viewProj,0)
            GLES30.glUniformMatrix4fv(sporeModelLoc,1,false,baseModel,0)
            GLES30.glUniform1f(sporeTimeLoc,flowTime)
            GLES30.glUniform1f(sporeAmountLoc,sporeAmount.coerceIn(0f,1f))
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA,GLES30.GL_ONE)
            GLES30.glDepthMask(false)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER,sporeVbo)
            val particleStride=7*4
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0,3,GLES30.GL_FLOAT,false,particleStride,0)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1,4,GLES30.GL_FLOAT,false,particleStride,12)
            GLES30.glDrawArrays(GLES30.GL_POINTS,0,sporeCount)
            GLES30.glDisableVertexAttribArray(0)
            GLES30.glDisableVertexAttribArray(1)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER,0)
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
        }
    }

    companion object {
        private const val SPORE_VERTEX = """#version 300 es
precision highp float;
layout(location=0) in vec3 aPosition;
layout(location=1) in vec4 aSeed;
uniform mat4 uViewProj;
uniform mat4 uModel;
uniform float uTime;
uniform float uSpore;
out float vAlpha;
out vec3 vColor;
void main() {
    float phase=uTime*1.15+aSeed.x*6.2831853;
    vec3 p=aPosition*(1.0+uSpore*0.48);
    p.x+=sin(phase+aSeed.y*5.0)*(12.0+uSpore*75.0);
    p.y+=cos(phase*0.83+aSeed.z*5.0)*(10.0+uSpore*58.0);
    p.z+=sin(phase*0.69+aSeed.w*4.0)*(14.0+uSpore*88.0);
    float orbit=uTime*0.22+(aSeed.z-0.5)*0.55;
    float ox=p.x*cos(orbit)-p.z*sin(orbit)*0.10;
    p.z=p.z*cos(orbit)+p.x*sin(orbit)*0.10;
    p.x=ox;
    vec4 clip=uViewProj*uModel*vec4(p,1.0);
    gl_Position=clip;
    gl_PointSize=clamp((15.0+10.0*aSeed.y)*(0.55+uSpore*1.6)/max(1.0,clip.w),2.0,15.0);
    vAlpha=uSpore*(0.24+0.76*aSeed.x);
    vColor=mix(vec3(0.10,0.42,1.0),vec3(0.58,0.24,1.0),aSeed.w);
}
"""
        private const val SPORE_FRAGMENT = """#version 300 es
precision highp float;
in float vAlpha;
in vec3 vColor;
out vec4 fragColor;
void main() {
    vec2 d=gl_PointCoord-vec2(0.5);
    float r=length(d);
    float halo=1.0-smoothstep(0.08,0.50,r);
    float core=1.0-smoothstep(0.0,0.16,r);
    float alpha=vAlpha*halo*0.82;
    fragColor=vec4(vColor*(0.75+core*0.9),alpha);
}
"""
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
uniform float uMetallic; uniform float uRoughness;
void main(){
vec3 texel=vec3(1.0);
if(uTextured==1) texel=texture(uAtlas,vUv).rgb;
vec3 albedo=uColor.rgb*texel;
vec3 n=normalize(vNormal); vec3 v=normalize(uCam-vWorld);
vec3 key=normalize(vec3(-0.48,0.82,0.55));
vec3 fill=normalize(vec3(0.18,-0.92,0.34));
vec3 rim=normalize(vec3(0.72,0.20,-0.42));
float ndl=max(dot(n,key),0.0);
float fillLight=max(dot(n,fill),0.0);
float rimLight=max(dot(n,rim),0.0);
float ambient=0.34;
float diffuse=ambient+0.62*ndl+0.30*fillLight+0.12*rimLight;
float rough=max(0.08,uRoughness);
float shininess=mix(92.0,12.0,rough);
float f0=mix(0.045,0.42,uMetallic);
float specKey=pow(max(dot(reflect(-key,n),v),0.0),shininess)*(0.12+f0*0.55);
float specFill=pow(max(dot(reflect(-fill,n),v),0.0),max(5.0,shininess*0.35))*0.055;
float fresnel=pow(1.0-max(dot(n,v),0.0),3.0);
vec3 coolRim=vec3(0.12,0.42,0.68)*fresnel*(0.18+0.42*rimLight);
vec3 pulseGlow=uEmissive*(0.32+0.10*sin(uTime*1.7));
vec3 c=albedo*diffuse+vec3(specKey+specFill)+coolRim+pulseGlow;
// Smooth spore-drive energy wash. Geometry remains intact; the whole ship
// fades coherently while a restrained blue-violet field builds around it.
float wave=0.5+0.5*sin(vWorld.y*0.055+vWorld.x*0.021-uTime*2.0);
float sporeGlow=uSpore*(0.18+0.22*wave);
c=mix(c,vec3(0.025,0.13,0.42),uSpore*0.42);
c+=vec3(0.04,0.25,0.82)*sporeGlow;
// Gentle filmic roll-off keeps highlights detailed rather than chalk-white.
c=max(c,vec3(0.0));
c=c/(vec3(0.82)+c*0.42);
float hullAlpha=1.0-smoothstep(0.68,0.98,uSpore);
fragColor=vec4(c, uColor.a*hullAlpha); }
"""
    }
}
