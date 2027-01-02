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
        val emissive: FloatArray, val metallic: Float, val roughness: Float, val aoStrength: Float,
        val pivot: FloatArray, val ring: Boolean, val innerRing: Boolean, val outerRing: Boolean,
        val baseTextureIndex: Int, val normalTextureIndex: Int, val ormTextureIndex: Int, val emissiveTextureIndex: Int
    )
    private var program = 0
    private var vbo = 0
    private var ibo = 0
    private var baseTextures = IntArray(0)
    private var normalTextures = IntArray(0)
    private var ormTextures = IntArray(0)
    private var emissiveTextures = IntArray(0)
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
    private var colorLoc = -1; private var emissiveLoc = -1
    private var metallicLoc = -1; private var roughnessLoc = -1; private var aoStrengthLoc = -1
    private var baseSamplerLoc = -1; private var normalSamplerLoc = -1
    private var ormSamplerLoc = -1; private var emissiveSamplerLoc = -1
    private var hasBaseLoc = -1; private var hasNormalLoc = -1; private var hasOrmLoc = -1; private var hasEmissiveLoc = -1
    private var timeLoc = -1; private var sporeLoc = -1; private var shipOpacityLoc = -1

    fun init() {
        runCatching {
            val raw = context.assets.open("discovery/discovery.mesh").use { it.readBytes() }
            val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            require(b.int == 0x32435344) { "Invalid Discovery mesh header" } // DSC2
            val vertexCount = b.int
            val indexCount = b.int
            require(vertexCount > 0 && indexCount > 0)
            val vertexBytes = vertexCount * 12 * 4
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
                    floats("color",4,floatArrayOf(1f,1f,1f,1f)),
                    floats("emissive",3,floatArrayOf(0f,0f,0f)),
                    o.optDouble("metallic",0.0).toFloat().coerceIn(0f,1f),
                    o.optDouble("roughness",1.0).toFloat().coerceIn(0.04f,1f),
                    o.optDouble("aoStrength",1.0).toFloat().coerceIn(0f,1f),
                    floats("pivot",3,floatArrayOf(0f,0f,0f)),
                    o.optBoolean("ring",false), o.optBoolean("innerRing",false), o.optBoolean("outerRing",false),
                    o.optInt("baseTextureIndex",-1), o.optInt("normalTextureIndex",-1),
                    o.optInt("ormTextureIndex",-1), o.optInt("emissiveTextureIndex",-1))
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
            metallicLoc=GLES30.glGetUniformLocation(program,"uMetallic")
            roughnessLoc=GLES30.glGetUniformLocation(program,"uRoughness")
            aoStrengthLoc=GLES30.glGetUniformLocation(program,"uAoStrength")
            baseSamplerLoc=GLES30.glGetUniformLocation(program,"uBaseMap")
            normalSamplerLoc=GLES30.glGetUniformLocation(program,"uNormalMap")
            ormSamplerLoc=GLES30.glGetUniformLocation(program,"uOrmMap")
            emissiveSamplerLoc=GLES30.glGetUniformLocation(program,"uEmissiveMap")
            hasBaseLoc=GLES30.glGetUniformLocation(program,"uHasBase")
            hasNormalLoc=GLES30.glGetUniformLocation(program,"uHasNormal")
            hasOrmLoc=GLES30.glGetUniformLocation(program,"uHasOrm")
            hasEmissiveLoc=GLES30.glGetUniformLocation(program,"uHasEmissive")
            timeLoc=GLES30.glGetUniformLocation(program,"uTime")
            sporeLoc=GLES30.glGetUniformLocation(program,"uSpore")
            shipOpacityLoc=GLES30.glGetUniformLocation(program,"uShipOpacity")
            val counts = JSONObject(json).getJSONObject("textureCounts")
            baseTextures = loadTextureSet("base",counts.optInt("base",0))
            normalTextures = loadTextureSet("normal",counts.optInt("normal",0))
            ormTextures = loadTextureSet("orm",counts.optInt("orm",0))
            emissiveTextures = loadTextureSet("emissive",counts.optInt("emissive",0))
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

    private fun loadTextureSet(kind: String, countValue: Int): IntArray {
        val count = countValue.coerceIn(0,16)
        val ids = IntArray(count)
        if (count == 0) return ids
        GLES30.glGenTextures(count,ids,0)
        for (i in 0 until count) {
            val bitmap = runCatching {
                context.assets.open("discovery/discovery_${kind}_%02d.webp".format(i)).use { BitmapFactory.decodeStream(it) }
            }.getOrNull() ?: continue
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,ids[i])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MIN_FILTER,GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MAG_FILTER,GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_WRAP_S,GLES30.GL_REPEAT)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_WRAP_T,GLES30.GL_REPEAT)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D,0,bitmap,0)
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,0)
            bitmap.recycle()
        }
        return ids
    }

    fun draw(viewProj: FloatArray, baseModel: FloatArray, cameraX: Float, cameraY: Float, cameraZ: Float, flowTime: Float, sporeAmount: Float = 0f, shipSpinDegrees: Float = 0f, shipOpacity: Float = 1f) {
        if (!ready) return
        // GLB contains deliberately open-sided hull sheets and ventral detail.
        // Render both sides so the underside does not vanish under global back-face culling.
        val wasCullEnabled = GLES30.glIsEnabled(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glUseProgram(program)
        GLES30.glUniform1i(baseSamplerLoc,0)
        GLES30.glUniform1i(normalSamplerLoc,1)
        GLES30.glUniform1i(ormSamplerLoc,2)
        GLES30.glUniform1i(emissiveSamplerLoc,3)
        GLES30.glUniformMatrix4fv(viewLoc,1,false,viewProj,0)
        GLES30.glUniform3f(camLoc,cameraX,cameraY,cameraZ)
        GLES30.glUniform1f(timeLoc,flowTime)
        GLES30.glUniform1f(sporeLoc,sporeAmount.coerceIn(0f,1f))
        GLES30.glUniform1f(shipOpacityLoc,shipOpacity.coerceIn(0f,1f))
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER,vbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER,ibo)
        val stride=48
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0,3,GLES30.GL_FLOAT,false,stride,0)
        GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1,3,GLES30.GL_FLOAT,false,stride,12)
        GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2,2,GLES30.GL_FLOAT,false,stride,24)
        GLES30.glEnableVertexAttribArray(3); GLES30.glVertexAttribPointer(3,4,GLES30.GL_FLOAT,false,stride,32)
        for (part in parts) {
            System.arraycopy(baseModel,0,modelScratch,0,16)
            val isInnerRing = part.innerRing
            // Hull and outer ring spin around the longitudinal Z axis.
            // Hold the inner saucer ring still for the duration of the spore manoeuvre.
            if (shipSpinDegrees != 0f && !isInnerRing) {
                Matrix.rotateM(modelScratch,0,shipSpinDegrees,0f,0f,1f)
            }
            if (part.ring) {
                val ringSpeed = if (isInnerRing) 34f else -24f
                val angle = (flowTime * ringSpeed) % 360f
                Matrix.translateM(modelScratch,0,part.pivot[0],part.pivot[1],part.pivot[2])
                Matrix.rotateM(modelScratch,0,angle,0f,1f,0f)
                Matrix.translateM(modelScratch,0,-part.pivot[0],-part.pivot[1],-part.pivot[2])
            }
            GLES30.glUniformMatrix4fv(modelLoc,1,false,modelScratch,0)
            GLES30.glUniform4fv(colorLoc,1,part.color,0)
            GLES30.glUniform3fv(emissiveLoc,1,part.emissive,0)
            GLES30.glUniform1f(metallicLoc,part.metallic)
            GLES30.glUniform1f(roughnessLoc,part.roughness)
            GLES30.glUniform1f(aoStrengthLoc,part.aoStrength)
            val baseId = part.baseTextureIndex.takeIf { it in baseTextures.indices }?.let { baseTextures[it] } ?: 0
            val normalId = part.normalTextureIndex.takeIf { it in normalTextures.indices }?.let { normalTextures[it] } ?: 0
            val ormId = part.ormTextureIndex.takeIf { it in ormTextures.indices }?.let { ormTextures[it] } ?: 0
            val emissiveId = part.emissiveTextureIndex.takeIf { it in emissiveTextures.indices }?.let { emissiveTextures[it] } ?: 0
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,baseId)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,normalId)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE2); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,ormId)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE3); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,emissiveId)
            GLES30.glUniform1i(hasBaseLoc,if(baseId!=0) 1 else 0)
            GLES30.glUniform1i(hasNormalLoc,if(normalId!=0) 1 else 0)
            GLES30.glUniform1i(hasOrmLoc,if(ormId!=0) 1 else 0)
            GLES30.glUniform1i(hasEmissiveLoc,if(emissiveId!=0) 1 else 0)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES,part.count,GLES30.GL_UNSIGNED_INT,part.first*4)
        }
        GLES30.glDisableVertexAttribArray(0); GLES30.glDisableVertexAttribArray(1); GLES30.glDisableVertexAttribArray(2); GLES30.glDisableVertexAttribArray(3)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER,0); GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER,0)
        for (unit in 0..3) { GLES30.glActiveTexture(GLES30.GL_TEXTURE0+unit); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,0) }
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        if (wasCullEnabled) GLES30.glEnable(GLES30.GL_CULL_FACE)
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
layout(location=0) in vec3 aPos;
layout(location=1) in vec3 aNormal;
layout(location=2) in vec2 aUv;
layout(location=3) in vec4 aTangent;
uniform mat4 uViewProj;
uniform mat4 uModel;
out vec3 vNormal;
out vec3 vTangent;
out float vHandedness;
out vec3 vWorld;
out vec2 vUv;
void main(){
    vec4 world=uModel*vec4(aPos,1.0);
    mat3 normalMatrix=mat3(uModel);
    vec3 n=normalize(normalMatrix*aNormal);
    vec3 t=normalize(normalMatrix*aTangent.xyz);
    t=normalize(t-n*dot(n,t));
    vWorld=world.xyz;
    vNormal=n;
    vTangent=t;
    vHandedness=aTangent.w;
    vUv=aUv;
    gl_Position=uViewProj*world;
}
"""
        private const val FRAGMENT = """#version 300 es
precision highp float;
in vec3 vNormal;
in vec3 vTangent;
in float vHandedness;
in vec3 vWorld;
in vec2 vUv;
out vec4 fragColor;
uniform vec3 uCam;
uniform vec4 uColor;
uniform vec3 uEmissive;
uniform float uMetallic;
uniform float uRoughness;
uniform float uAoStrength;
uniform int uHasBase;
uniform int uHasNormal;
uniform int uHasOrm;
uniform int uHasEmissive;
uniform sampler2D uBaseMap;
uniform sampler2D uNormalMap;
uniform sampler2D uOrmMap;
uniform sampler2D uEmissiveMap;
uniform float uTime;
uniform float uSpore;
uniform float uShipOpacity;
const float PI=3.14159265359;

vec3 srgbToLinear(vec3 c){
    return mix(c/12.92,pow((c+0.055)/1.055,vec3(2.4)),step(vec3(0.04045),c));
}
vec3 linearToSrgb(vec3 c){
    c=max(c,vec3(0.0));
    return mix(c*12.92,1.055*pow(c,vec3(1.0/2.4))-0.055,step(vec3(0.0031308),c));
}
float distributionGGX(float ndh,float roughness){
    float a=roughness*roughness; float a2=a*a;
    float d=ndh*ndh*(a2-1.0)+1.0;
    return a2/max(PI*d*d,0.0001);
}
float geometrySchlick(float ndv,float roughness){
    float r=roughness+1.0; float k=(r*r)/8.0;
    return ndv/max(ndv*(1.0-k)+k,0.0001);
}
vec3 fresnelSchlick(float cosTheta,vec3 f0){
    return f0+(1.0-f0)*pow(1.0-cosTheta,5.0);
}
vec3 directLight(vec3 n,vec3 v,vec3 l,vec3 albedo,float metallic,float roughness){
    vec3 h=normalize(v+l);
    float ndl=max(dot(n,l),0.0);
    float ndv=max(dot(n,v),0.001);
    float ndh=max(dot(n,h),0.0);
    float hdotv=max(dot(h,v),0.0);
    vec3 f0=mix(vec3(0.04),albedo,metallic);
    vec3 f=fresnelSchlick(hdotv,f0);
    float d=distributionGGX(ndh,roughness);
    float g=geometrySchlick(ndv,roughness)*geometrySchlick(ndl,roughness);
    vec3 spec=(d*g*f)/max(4.0*ndv*max(ndl,0.001),0.001);
    vec3 kd=(1.0-f)*(1.0-metallic);
    return (kd*albedo/PI+spec)*ndl;
}
void main(){
    vec3 baseSample=vec3(1.0);
    if(uHasBase==1) baseSample=srgbToLinear(texture(uBaseMap,vUv).rgb);
    vec3 albedo=uColor.rgb*baseSample;
    float metallic=clamp(uMetallic,0.0,1.0);
    float roughness=clamp(uRoughness,0.08,1.0);
    float ao=1.0;
    if(uHasOrm==1){
        vec3 orm=texture(uOrmMap,vUv).rgb;
        ao=mix(1.0,orm.r,clamp(uAoStrength,0.0,1.0));
        roughness=clamp(roughness*orm.g,0.08,1.0);
        metallic=clamp(metallic*orm.b,0.0,1.0);
    }
    vec3 n=normalize(vNormal);
    if(!gl_FrontFacing) n=-n;
    if(uHasNormal==1){
        vec3 t=normalize(vTangent-n*dot(n,vTangent));
        vec3 b=normalize(cross(n,t))*vHandedness;
        vec3 sampled=texture(uNormalMap,vUv).xyz*2.0-1.0;
        n=normalize(mat3(t,b,n)*sampled);
    }
    vec3 v=normalize(uCam-vWorld);
    vec3 key=normalize(vec3(-0.48,0.82,0.55));
    vec3 fill=normalize(vec3(0.18,-0.92,0.34));
    vec3 rim=normalize(vec3(0.72,0.20,-0.42));
    vec3 ambient=albedo*(0.25+0.12*max(n.y,0.0))*ao;
    vec3 keyRadiance=vec3(2.15,2.05,1.92);
    vec3 fillRadiance=vec3(0.72,0.86,1.10);
    vec3 lighting=ambient
        +directLight(n,v,key,albedo,metallic,roughness)*keyRadiance
        +directLight(n,v,fill,albedo,metallic,roughness)*fillRadiance;
    float fresnel=pow(1.0-max(dot(n,v),0.0),3.0);
    lighting+=vec3(0.08,0.22,0.38)*fresnel*(0.12+0.25*max(dot(n,rim),0.0));
    vec3 emission=uEmissive;
    if(uHasEmissive==1) emission*=srgbToLinear(texture(uEmissiveMap,vUv).rgb);
    lighting+=emission;
    float wave=0.5+0.5*sin(vWorld.y*0.055+vWorld.x*0.021-uTime*2.0);
    lighting=mix(lighting,vec3(0.025,0.13,0.42),uSpore*0.18);
    lighting+=vec3(0.035,0.20,0.72)*uSpore*(0.12+0.16*wave);
    lighting=lighting/(vec3(1.0)+lighting*0.20);
    vec3 outColor=linearToSrgb(lighting);
    float hullAlpha=uShipOpacity;
    fragColor=vec4(outColor,uColor.a*hullAlpha);
}
"""

    }
}
