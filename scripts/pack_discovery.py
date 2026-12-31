#!/usr/bin/env python3
"""Pack Discovery GLB geometry and complete glTF PBR material maps for GLES3."""
import hashlib, json, struct, sys
from pathlib import Path
import numpy as np
import trimesh
from PIL import Image

source = Path(sys.argv[1] if len(sys.argv) > 1 else 'discovery.glb')
out = Path(sys.argv[2] if len(sys.argv) > 2 else 'app/src/main/assets/discovery')
out.mkdir(parents=True, exist_ok=True)

scene = trimesh.load(source, force='scene', process=False)
parts, vertices, indices = [], [], []
vertex_base = index_base = 0
texture_cache = {kind: {} for kind in ('base', 'normal', 'orm', 'emissive')}

def pack_texture(image, kind):
    if image is None:
        return -1
    image = image.convert('RGBA')
    digest = hashlib.sha256(image.tobytes() + str(image.size).encode()).hexdigest()
    if digest in texture_cache[kind]:
        return texture_cache[kind][digest]
    index = len(texture_cache[kind])
    texture_cache[kind][digest] = index
    image.save(out / f'discovery_{kind}_{index:02d}.webp', 'WEBP', quality=100, method=6, lossless=(kind != 'base'))
    return index

def rgba_factor(value):
    if value is None:
        return [1.0, 1.0, 1.0, 1.0]
    a = np.asarray(value, dtype=float).reshape(-1)
    if len(a) < 4:
        a = np.pad(a, (0, 4-len(a)), constant_values=1.0)
    if np.max(a) > 1.0:
        a = a / 255.0
    return np.clip(a[:4], 0.0, 1.0).tolist()

def make_tangents(pos, normals, uv, faces):
    tangent = np.zeros_like(pos, dtype=np.float64)
    bitangent = np.zeros_like(pos, dtype=np.float64)
    for tri in faces:
        i0, i1, i2 = map(int, tri)
        e1, e2 = pos[i1]-pos[i0], pos[i2]-pos[i0]
        d1, d2 = uv[i1]-uv[i0], uv[i2]-uv[i0]
        det = d1[0]*d2[1] - d1[1]*d2[0]
        if abs(det) < 1e-10:
            continue
        inv = 1.0 / det
        t = (e1*d2[1] - e2*d1[1]) * inv
        b = (e2*d1[0] - e1*d2[0]) * inv
        tangent[tri] += t
        bitangent[tri] += b
    out_t = np.zeros((len(pos), 4), dtype=np.float64)
    for i, (n, t, b) in enumerate(zip(normals, tangent, bitangent)):
        t = t - n * np.dot(n, t)
        length = np.linalg.norm(t)
        if length < 1e-8:
            axis = np.array([0.0, 1.0, 0.0]) if abs(n[1]) < 0.9 else np.array([1.0, 0.0, 0.0])
            t = np.cross(axis, n)
            length = max(np.linalg.norm(t), 1e-8)
        t = t / length
        handed = -1.0 if np.dot(np.cross(n, t), b) < 0.0 else 1.0
        out_t[i, :3] = t
        out_t[i, 3] = handed
    return out_t.astype(np.float32)

def connected_vertex_components(edges, vertex_count):
    # Small deterministic union-find implementation; no networkx/scipy backend needed.
    parent = list(range(vertex_count))
    rank = [0] * vertex_count
    def find(x):
        while parent[x] != x:
            parent[x] = parent[parent[x]]
            x = parent[x]
        return x
    def union(a, b):
        ra, rb = find(int(a)), find(int(b))
        if ra == rb:
            return
        if rank[ra] < rank[rb]:
            ra, rb = rb, ra
        parent[rb] = ra
        if rank[ra] == rank[rb]:
            rank[ra] += 1
    for a, b in edges:
        union(a, b)
    groups = {}
    for vertex in range(vertex_count):
        root = find(vertex)
        groups.setdefault(root, []).append(vertex)
    return [np.asarray(ids, dtype=np.int64) for ids in groups.values() if ids]

def process_part(node_name, mesh, transform, ring_role='fixed'):
    global vertex_base, index_base
    if not isinstance(mesh, trimesh.Trimesh) or len(mesh.vertices) == 0:
        return
    pos = trimesh.transform_points(mesh.vertices, transform)
    normal_matrix = np.linalg.inv(transform[:3, :3]).T
    normals = mesh.vertex_normals @ normal_matrix.T
    lengths = np.linalg.norm(normals, axis=1)
    lengths[lengths < 1e-9] = 1.0
    normals = normals / lengths[:, None]
    uv = mesh.visual.uv
    if uv is None:
        uv = np.zeros((len(pos), 2), dtype=np.float64)
    else:
        # trimesh flips glTF V on import; restore original glTF UVs because
        # Android GLUtils uploads the Bitmap with the top row at texture V=0.
        uv = np.asarray(uv, dtype=np.float64).copy()
        uv[:, 1] = 1.0 - uv[:, 1]

    mat = getattr(mesh.visual, 'material', None)
    base_tex = getattr(mat, 'baseColorTexture', None) if mat else None
    normal_tex = getattr(mat, 'normalTexture', None) if mat else None
    orm_tex = (getattr(mat, 'metallicRoughnessTexture', None) or
               getattr(mat, 'occlusionTexture', None)) if mat else None
    emissive_tex = getattr(mat, 'emissiveTexture', None) if mat else None
    tex_indices = {
        'base': pack_texture(base_tex, 'base'),
        'normal': pack_texture(normal_tex, 'normal'),
        'orm': pack_texture(orm_tex, 'orm'),
        'emissive': pack_texture(emissive_tex, 'emissive')
    }
    color = rgba_factor(getattr(mat, 'baseColorFactor', None) if mat else None)
    emissive = getattr(mat, 'emissiveFactor', [0.0, 0.0, 0.0]) if mat else [0.0, 0.0, 0.0]
    emissive = np.asarray(emissive if emissive is not None else [0,0,0], dtype=float).reshape(-1)
    if len(emissive) < 3:
        emissive = np.pad(emissive, (0, 3-len(emissive)))
    # The GLB deliberately uses an emissive map for hull windows; do not flatten
    # it into a constant white glow. The map supplies the spatial light pattern.
    metallic = float(getattr(mat, 'metallicFactor', 1.0) if mat else 0.0)
    roughness = float(getattr(mat, 'roughnessFactor', 1.0) if mat else 1.0)
    ao_strength = float(getattr(mat, 'occlusionTextureStrength', 0.65) if mat else 1.0)
    if node_name == 'Saucer_Ring_Trusses':
        # Preserve structural contrast without crushing the underside to black.
        color = [0.16, 0.18, 0.22, 1.0]
        metallic = 0.32
        roughness = 0.68
    tangents = make_tangents(pos, normals, uv, mesh.faces)
    for p, n, t, tan in zip(pos, normals, uv, tangents):
        vertices.append((*map(float,p), *map(float,n), float(t[0]), float(t[1]), *map(float,tan)))
    face = mesh.faces.astype(np.uint32).reshape(-1)
    indices.extend((face + vertex_base).tolist())
    is_ring = ring_role in ('inner', 'outer')
    parts.append({
        'name': node_name, 'firstIndex': index_base, 'indexCount': int(len(face)),
        'color': color, 'emissive': emissive[:3].tolist(),
        'metallic': metallic, 'roughness': roughness, 'aoStrength': ao_strength,
        'pivot': [0.0, 14.0, 217.25] if is_ring else [0.0,0.0,0.0],
        'ring': is_ring, 'innerRing': ring_role == 'inner', 'outerRing': ring_role == 'outer',
        'baseTextureIndex': tex_indices['base'], 'normalTextureIndex': tex_indices['normal'],
        'ormTextureIndex': tex_indices['orm'], 'emissiveTextureIndex': tex_indices['emissive'],
        'textured': tex_indices['base'] >= 0
    })
    vertex_base += len(pos)
    index_base += len(face)

for node in scene.graph.nodes_geometry:
    transform, geometry_name = scene.graph[node]
    mesh = scene.geometry[geometry_name]
    if node != 'Spore_Ring_Channels':
        role = 'inner' if node == 'Saucer_Ring_Inner' else 'outer' if node == 'Saucer_Ring_Outer' else 'fixed'
        process_part(str(node), mesh, transform, role)
        continue

    # This source mesh is a compound object: separate inner/outer cyan tracks,
    # the fixed outer-rim track, ventral dome ring and bridge details.
    # Split connected components so tracks rotate with their matching hull rings.
    components = connected_vertex_components(mesh.edges_unique, len(mesh.vertices))
    component_records = []
    for ids in components:
        mask = np.isin(mesh.faces, ids).all(axis=1)
        faces = mesh.faces[mask]
        if len(faces) == 0:
            continue
        unique = np.unique(faces)
        remap = np.full(len(mesh.vertices), -1, dtype=np.int64)
        remap[unique] = np.arange(len(unique))
        sub = trimesh.Trimesh(vertices=mesh.vertices[unique],
                              faces=remap[faces], process=False)
        if mesh.visual.uv is not None:
            from trimesh.visual.texture import TextureVisuals
            sub.visual = TextureVisuals(uv=np.asarray(mesh.visual.uv)[unique],
                                        material=mesh.visual.material)
        radial = np.median(np.sqrt(sub.vertices[:,0]**2 +
                                   (sub.vertices[:,2]-217.25)**2))
        if 48.0 <= radial <= 78.0:
            role = 'inner'
        elif 78.0 < radial <= 112.0:
            role = 'outer'
        else:
            role = 'fixed'
        component_records.append((role, radial, sub))
    component_records.sort(key=lambda item: (item[0], item[1]))
    for ci, (role, radial, sub) in enumerate(component_records):
        process_part(f'Spore_Channel_{role}_{ci:02d}', sub, transform, role)

with (out/'discovery.mesh').open('wb') as f:
    f.write(b'DSC2')
    f.write(struct.pack('<II', len(vertices), len(indices)))
    for v in vertices:
        f.write(struct.pack('<12f', *v))
    for i in indices:
        f.write(struct.pack('<I', i))

counts = {kind: len(texture_cache[kind]) for kind in texture_cache}
metadata = {'format':'DSC2','vertexStrideFloats':12,'textureCounts':counts,'parts':parts}
(out/'discovery_parts.json').write_text(json.dumps(metadata, indent=2) + chr(10), encoding='utf-8')
print(f'Packed {len(parts)} parts, {vertex_base} vertices, {index_base//3} triangles; textures={counts}')
