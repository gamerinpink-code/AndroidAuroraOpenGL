package com.aom.auroravisualiser.gl

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.GLUtils
import android.util.Log
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Dedicated renderer for the Gemini-supplied Enterprise NX-01.
 *
 * The model is packed offline from the supplied glTF into an indexed mesh bundle.
 * Original UVs and the albedo, metallic/roughness/AO, tangent-normal and emissive
 * maps are retained. Other ships continue to use StarshipMesh.
 */
class Nx01Model(private val context: Context) {
    private data class Submesh(
        val material: Int,
        val firstIndex: Int,
        val indexCount: Int
    )

    private data class Material(
        val color: FloatArray,
        val emissive: FloatArray,
        val metallic: Float,
        val roughness: Float
    )

    private var program = 0
    private var vertexBuffer = 0
    private var indexBuffer = 0
    private var indexCount = 0
    private var submeshes: List<Submesh> = emptyList()
    private val textures = IntArray(4)
    var ready: Boolean = false
        private set

    private var viewProjLoc = -1
    private var modelLoc = -1
    private var camPosLoc = -1
    private var materialLoc = -1
    private var baseColorLoc = -1
    private var emissiveLoc = -1
    private var metallicLoc = -1
    private var roughnessLoc = -1
    private var flowTimeLoc = -1
    private var bassLoc = -1
    private var beatLoc = -1
    private var positionMinLoc = -1
    private var positionExtentLoc = -1
    private val positionMin = FloatArray(3)
    private val positionExtent = FloatArray(3)

    // Indices follow the source GLB material order exactly:
    // primary hull, dark hull, hull accent, gunmetal, copper deflector,
    // deflector glow, bussard glow, warp grille, impulse glow, warm windows, port nav light.
    private val materials = arrayOf(
        Material(floatArrayOf(1f, 1f, 1f, 1f), floatArrayOf(0f, 0f, 0f), 0.58f, 0.72f),
        Material(floatArrayOf(0.76f, 0.78f, 0.82f, 1f), floatArrayOf(0f, 0f, 0f), 0.48f, 0.78f),
        Material(floatArrayOf(0.90f, 0.89f, 0.86f, 1f), floatArrayOf(0f, 0f, 0f), 0.52f, 0.70f),
        Material(floatArrayOf(0.22f, 0.25f, 0.28f, 1f), floatArrayOf(0f, 0f, 0f), 0.86f, 0.40f),
        Material(floatArrayOf(0.72f, 0.46f, 0.26f, 1f), floatArrayOf(0.025f, 0.012f, 0.004f), 0.78f, 0.34f),
        Material(floatArrayOf(0.48f, 0.86f, 1f, 1f), floatArrayOf(0.12f, 0.48f, 0.62f), 0.05f, 0.24f),
        Material(floatArrayOf(1f, 0.36f, 0.10f, 1f), floatArrayOf(0.42f, 0.08f, 0.015f), 0.08f, 0.30f),
        Material(floatArrayOf(0.28f, 0.78f, 1f, 1f), floatArrayOf(0.08f, 0.38f, 0.58f), 0.08f, 0.26f),
        Material(floatArrayOf(1f, 0.46f, 0.14f, 1f), floatArrayOf(0.38f, 0.10f, 0.02f), 0.05f, 0.28f),
        Material(floatArrayOf(1f, 0.93f, 0.78f, 1f), floatArrayOf(0.48f, 0.36f, 0.18f), 0f, 0.34f),
        Material(floatArrayOf(1f, 0.14f, 0.10f, 1f), floatArrayOf(0.48f, 0.035f, 0.02f), 0f, 0.30f)
    )

    fun init() {
        ready = false
        try {
            val entries = readBundle()
            val meshGzip = entries["nx01.mesh.gz"] ?: error("NX-01 mesh payload is missing")
            val meshBytes = GZIPInputStream(ByteArrayInputStream(meshGzip)).use { it.readBytes() }
            parseAndUploadMesh(meshBytes)

            uploadTexture(0, entries["nx01_albedo.webp"] ?: error("NX-01 albedo texture is missing"))
            uploadTexture(1, entries["nx01_mrao.webp"] ?: error("NX-01 metallic/roughness texture is missing"))
            uploadTexture(2, entries["nx01_normal.webp"] ?: error("NX-01 normal texture is missing"))
            uploadTexture(3, entries["nx01_emissive.webp"] ?: error("NX-01 emissive texture is missing"))

            program = ShaderCompiler.buildProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            check(program != 0) { "NX-01 PBR shader failed to link" }
            viewProjLoc = GLES30.glGetUniformLocation(program, "uViewProj")
            modelLoc = GLES30.glGetUniformLocation(program, "uModel")
            camPosLoc = GLES30.glGetUniformLocation(program, "uCamPos")
            materialLoc = GLES30.glGetUniformLocation(program, "uMaterialId")
            baseColorLoc = GLES30.glGetUniformLocation(program, "uBaseColor")
            emissiveLoc = GLES30.glGetUniformLocation(program, "uEmissive")
            metallicLoc = GLES30.glGetUniformLocation(program, "uMetallic")
            roughnessLoc = GLES30.glGetUniformLocation(program, "uRoughness")
            flowTimeLoc = GLES30.glGetUniformLocation(program, "uFlowTime")
            bassLoc = GLES30.glGetUniformLocation(program, "uBass")
            beatLoc = GLES30.glGetUniformLocation(program, "uBeat")
            positionMinLoc = GLES30.glGetUniformLocation(program, "uPositionMin")
            positionExtentLoc = GLES30.glGetUniformLocation(program, "uPositionExtent")

            GLES30.glUseProgram(program)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uAlbedoMap"), 0)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uMraoMap"), 1)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uNormalMap"), 2)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uEmissiveMap"), 3)
            GLES30.glUseProgram(0)
            ready = true
            Log.i("AuroraGL", "NX-01 model loaded: 9,229 vertices, 15,952 triangles, 49 parts")
        } catch (t: Throwable) {
            ready = false
            Log.e("AuroraGL", "NX-01 model load failed", t)
        }
    }

    private fun readBundle(): Map<String, ByteArray> {
        val result = HashMap<String, ByteArray>()
        context.assets.open("nx01/NX01_BUNDLE.zip").use { raw ->
            ZipInputStream(raw).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!entry.isDirectory) {
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = zip.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                        }
                        result[entry.name] = out.toByteArray()
                    }
                    zip.closeEntry()
                }
            }
        }
        return result
    }

    private fun parseAndUploadMesh(bytes: ByteArray) {
        val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(data.remaining() >= 44) { "NX-01 mesh header is truncated" }
        val magic = ByteArray(4)
        data.get(magic)
        require(String(magic, Charsets.US_ASCII) == "NXQ1") { "NX-01 quantized mesh signature is invalid" }
        val vertexCount = data.int
        val indexTotal = data.int
        val submeshTotal = data.int
        val strideBytes = data.int
        require(vertexCount in 1..65535 && indexTotal > 0 && submeshTotal in 1..128 && strideBytes == 16) {
            "NX-01 mesh dimensions are invalid"
        }
        repeat(3) { positionMin[it] = data.float }
        repeat(3) { positionExtent[it] = data.float }

        val vertexBytes = vertexCount * strideBytes
        val indexBytes = indexTotal * 2
        val expected = 44L + vertexBytes + indexBytes + submeshTotal * 12L
        require(expected == bytes.size.toLong()) { "NX-01 mesh payload length does not match its header" }

        val vertexData = ByteArray(vertexBytes)
        data.position(44)
        data.get(vertexData)
        data.position(44 + vertexBytes)
        val indexData = ShortArray(indexTotal)
        data.asShortBuffer().get(indexData)
        data.position(44 + vertexBytes + indexBytes)

        val draws = ArrayList<Submesh>(submeshTotal)
        repeat(submeshTotal) {
            val material = data.int
            val first = data.int
            val count = data.int
            require(material in materials.indices && first >= 0 && count > 0 && first + count <= indexTotal) {
                "NX-01 submesh descriptor is invalid"
            }
            draws.add(Submesh(material, first, count))
        }

        val vb = ByteBuffer.allocateDirect(vertexData.size).order(ByteOrder.nativeOrder())
            .put(vertexData).apply { position(0) }
        val ib = ByteBuffer.allocateDirect(indexData.size * 2).order(ByteOrder.nativeOrder())
            .asShortBuffer().put(indexData).apply { position(0) }

        val vIds = IntArray(1)
        GLES30.glGenBuffers(1, vIds, 0)
        vertexBuffer = vIds[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vertexBuffer)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertexData.size, vb, GLES30.GL_STATIC_DRAW)

        val iIds = IntArray(1)
        GLES30.glGenBuffers(1, iIds, 0)
        indexBuffer = iIds[0]
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, indexBuffer)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indexData.size * 2, ib, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)

        indexCount = indexTotal
        submeshes = draws
    }

    private fun uploadTexture(slot: Int, encoded: ByteArray) {
        val bitmap = BitmapFactory.decodeByteArray(encoded, 0, encoded.size)
            ?: error("NX-01 texture $slot could not be decoded")
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        textures[slot] = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[slot])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        bitmap.recycle()
    }

    fun draw(
        viewProj: FloatArray,
        model: FloatArray,
        cameraX: Float, cameraY: Float, cameraZ: Float,
        flowTime: Float,
        bass: Float,
        beat: Float
    ) {
        if (!ready || program == 0 || vertexBuffer == 0 || indexBuffer == 0 || indexCount == 0) return

        GLES30.glUseProgram(program)
        GLES30.glUniformMatrix4fv(viewProjLoc, 1, false, viewProj, 0)
        GLES30.glUniformMatrix4fv(modelLoc, 1, false, model, 0)
        GLES30.glUniform3f(camPosLoc, cameraX, cameraY, cameraZ)
        GLES30.glUniform1f(flowTimeLoc, flowTime)
        GLES30.glUniform1f(bassLoc, bass)
        GLES30.glUniform1f(beatLoc, beat)
        GLES30.glUniform3fv(positionMinLoc, 1, positionMin, 0)
        GLES30.glUniform3fv(positionExtentLoc, 1, positionExtent, 0)

        for (unit in 0..3) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[unit])
        }

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vertexBuffer)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, indexBuffer)
        val stride = 16
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_UNSIGNED_SHORT, true, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_SHORT, true, stride, 6)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_UNSIGNED_SHORT, true, stride, 12)

        for (draw in submeshes) {
            val material = materials[draw.material]
            GLES30.glUniform1i(materialLoc, draw.material)
            GLES30.glUniform4fv(baseColorLoc, 1, material.color, 0)
            GLES30.glUniform3fv(emissiveLoc, 1, material.emissive, 0)
            GLES30.glUniform1f(metallicLoc, material.metallic)
            GLES30.glUniform1f(roughnessLoc, material.roughness)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, draw.indexCount, GLES30.GL_UNSIGNED_SHORT, draw.firstIndex * 2)
        }

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
        for (unit in 3 downTo 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        }
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    companion object {
        private const val VERTEX_SHADER = """#version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec2 aUv;
            uniform vec3 uPositionMin;
            uniform vec3 uPositionExtent;
            uniform mat4 uViewProj;
            uniform mat4 uModel;
            out vec3 vWorldPos;
            out vec3 vWorldNormal;
            out vec2 vUv;
            void main() {
                vec3 localPosition = uPositionMin + aPos * uPositionExtent;
                vec4 world = uModel * vec4(localPosition, 1.0);
                vWorldPos = world.xyz;
                vWorldNormal = normalize(mat3(uModel) * aNormal);
                vUv = aUv;
                gl_Position = uViewProj * world;
            }
        """

        private const val FRAGMENT_SHADER = """#version 300 es
            precision highp float;
            in vec3 vWorldPos;
            in vec3 vWorldNormal;
            in vec2 vUv;
            out vec4 fragColor;

            uniform vec3 uCamPos;
            uniform int uMaterialId;
            uniform vec4 uBaseColor;
            uniform vec3 uEmissive;
            uniform float uMetallic;
            uniform float uRoughness;
            uniform float uFlowTime;
            uniform float uBass;
            uniform float uBeat;
            uniform sampler2D uAlbedoMap;
            uniform sampler2D uMraoMap;
            uniform sampler2D uNormalMap;
            uniform sampler2D uEmissiveMap;

            const float PI = 3.14159265359;

            float distributionGGX(vec3 N, vec3 H, float roughness) {
                float a = roughness * roughness;
                float a2 = a * a;
                float nDotH = max(dot(N, H), 0.0);
                float d = nDotH * nDotH * (a2 - 1.0) + 1.0;
                return a2 / max(PI * d * d, 0.001);
            }

            float geometrySchlickGGX(float nDotV, float roughness) {
                float r = roughness + 1.0;
                float k = (r * r) / 8.0;
                return nDotV / max(nDotV * (1.0 - k) + k, 0.001);
            }

            float geometrySmith(vec3 N, vec3 V, vec3 L, float roughness) {
                return geometrySchlickGGX(max(dot(N, V), 0.0), roughness)
                     * geometrySchlickGGX(max(dot(N, L), 0.0), roughness);
            }

            vec3 fresnelSchlick(float cosTheta, vec3 f0) {
                return f0 + (1.0 - f0) * pow(1.0 - cosTheta, 5.0);
            }

            vec3 toneMap(vec3 x) {
                vec3 a = x * (2.51 * x + 0.03);
                vec3 b = x * (2.43 * x + 0.59) + 0.14;
                return clamp(a / b, 0.0, 1.0);
            }

            void main() {
                vec3 albedo = uBaseColor.rgb;
                float metallic = uMetallic;
                float roughness = clamp(uRoughness, 0.08, 1.0);
                float ao = 1.0;
                vec3 N = normalize(vWorldNormal);
                vec3 emissive = uEmissive;

                if (uMaterialId >= 0 && uMaterialId <= 2) {
                    vec3 texColor = texture(uAlbedoMap, vUv).rgb;
                    // Grade the authored hull map for a painted, off-white Starfleet finish.
                    // The source texture is intentionally light; a restrained neutral tint
                    // keeps it from clipping to featureless white under the scene lighting.
                    vec3 hullLinear = pow(max(texColor, vec3(0.0)), vec3(2.2));
                    // Add a restrained contrast curve to reveal the authored Aztec
                    // plating and panel boundaries at normal viewing distance.
                    vec3 hullDetail = clamp((hullLinear - vec3(0.40)) * 1.24 + vec3(0.40), 0.0, 1.0);
                    hullLinear = mix(hullLinear, hullDetail, 0.72);
                    // Keep the three hull regions neutral while preserving the finer
                    // tonal variation in the source titanium texture.
                    albedo = clamp(hullLinear * uBaseColor.rgb * vec3(0.96, 0.97, 0.99), 0.0, 1.0);
                    vec3 mrao = texture(uMraoMap, vUv).rgb;
                    // Slightly deepen recessed panel seams without crushing the hull.
                    ao = mix(1.0, mrao.r, 0.68);
                    roughness = clamp(mrao.g, 0.28, 0.98);
                    metallic = clamp(mrao.b * uMetallic, 0.0, 0.68);

                    vec3 dp1 = dFdx(vWorldPos);
                    vec3 dp2 = dFdy(vWorldPos);
                    vec2 duv1 = dFdx(vUv);
                    vec2 duv2 = dFdy(vUv);
                    float det = duv1.x * duv2.y - duv1.y * duv2.x;
                    if (abs(det) > 0.00001) {
                        vec3 T = normalize((dp1 * duv2.y - dp2 * duv1.y) / det);
                        vec3 B = normalize((-dp1 * duv2.x + dp2 * duv1.x) / det);
                        N = normalize(mat3(T, B, N) * (texture(uNormalMap, vUv).xyz * 2.0 - 1.0));
                    }
                    emissive *= pow(texture(uEmissiveMap, vUv).rgb, vec3(2.2));
                }

                vec3 V = normalize(uCamPos - vWorldPos);
                vec3 L = normalize(vec3(-0.42, 0.74, 0.53));
                vec3 H = normalize(V + L);
                float nDotL = max(dot(N, L), 0.0);
                float nDotV = max(dot(N, V), 0.001);

                vec3 f0 = mix(vec3(0.04), albedo, metallic);
                vec3 F = fresnelSchlick(max(dot(H, V), 0.0), f0);
                float D = distributionGGX(N, H, roughness);
                float G = geometrySmith(N, V, L, roughness);
                vec3 specular = (D * G * F) / max(4.0 * nDotV * max(nDotL, 0.001), 0.001);

                vec3 kD = (1.0 - F) * (1.0 - metallic);
                vec3 direct = (kD * albedo / PI + specular) * vec3(1.62, 1.66, 1.74) * nDotL;
                vec3 sky = mix(vec3(0.045, 0.052, 0.066), vec3(0.145, 0.16, 0.18), N.y * 0.5 + 0.5);
                vec3 ambient = sky * albedo * ao * (1.0 - metallic * 0.32);

                // A broad cool fill gives satin-titanium plates a soft studio reflection.
                vec3 fillDir = normalize(vec3(0.62, 0.16, -0.76));
                float fillGlint = pow(max(dot(reflect(-fillDir, N), V), 0.0), mix(10.0, 54.0, 1.0 - roughness));
                // Keep reflections broad and restrained: the hull should read as satin
                // painted alloy, not glossy injection-moulded plastic.
                vec3 fill = vec3(0.085, 0.12, 0.18) * fillGlint * (0.14 + metallic * 0.34);

                float pulse = 0.94 + 0.05 * sin(uFlowTime * 2.3) + uBass * 0.035 + uBeat * 0.07;
                vec3 color = ambient + direct + fill + emissive * pulse;
                color = toneMap(color);
                color = pow(max(color, vec3(0.0)), vec3(1.0 / 2.2));
                fragColor = vec4(color, 1.0);
            }
        """
    }
}
