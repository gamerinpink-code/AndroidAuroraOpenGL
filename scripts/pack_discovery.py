#!/usr/bin/env python3
"""Pack the supplied Discovery GLB into deterministic GLES-friendly buffers."""
import json, struct, sys, hashlib
from pathlib import Path
import trimesh

source = Path(sys.argv[1] if len(sys.argv) > 1 else 'discovery.glb')
out = Path(sys.argv[2] if len(sys.argv) > 2 else 'app/src/main/assets/discovery')
out.mkdir(parents=True, exist_ok=True)
scene = trimesh.load(source, force='scene', process=False)
parts=[]; vertices=[]; indices=[]; vertex_base=0; index_base=0
textures={}; texture_files=[]
for node in scene.graph.nodes_geometry:
    transform, geometry_name = scene.graph[node]
    mesh=scene.geometry[geometry_name]
    if not isinstance(mesh, trimesh.Trimesh) or len(mesh.vertices)==0: continue
    pos=trimesh.transform_points(mesh.vertices, transform)
    normals=mesh.vertex_normals @ transform[:3,:3].T
    lengths=(normals*normals).sum(axis=1)**0.5
    lengths[lengths<1e-9]=1
    normals=normals/lengths[:,None]
    uv=mesh.visual.uv if mesh.visual.uv is not None else [[0,0]]*len(pos)
    mat=getattr(mesh.visual,'material',None)
    tex=getattr(mat,'baseColorTexture',None) if mat else None
    texture_index=-1
    if tex is not None:
        image=tex.convert('RGBA')
        import io
        buf=io.BytesIO(); image.save(buf,format='PNG')
        digest=hashlib.sha256(buf.getvalue()).hexdigest()
        if digest not in textures:
            texture_index=len(textures)
            textures[digest]=texture_index
            filename=f'discovery_tex_{texture_index:02d}.webp'
            image.save(out/filename,'WEBP',quality=96,method=6)
            texture_files.append(filename)
        else:
            texture_index=textures[digest]
    factor=getattr(mat,'baseColorFactor',None) if mat else None
    if factor is None: factor=[210,220,235,255]
    color=[float(v)/255 for v in factor]
    emissive=getattr(mat,'emissiveFactor',[0,0,0])
    emissive=[0,0,0] if emissive is None else list(emissive)
    ring_name = f'{node} {geometry_name}'.lower().replace('-', '_').replace(' ', '_')
    spore_channels = 'spore_ring_channels' in ring_name
    inner_ring = 'saucer_ring_inner' in ring_name or spore_channels
    outer_ring = 'saucer_ring_outer' in ring_name
    ring = inner_ring or outer_ring
    pivot=([0.0,14.0,217.25] if spore_channels else list(transform[:3,3])) if ring else [0,0,0]
    for p,n,t in zip(pos,normals,uv): vertices.append((*map(float,p),*map(float,n),float(t[0]),float(t[1])))
    face=mesh.faces.astype('uint32').reshape(-1)
    indices.extend((face+vertex_base).tolist())
    parts.append({'name':str(node),'firstIndex':index_base,'indexCount':int(len(face)),
                  'color':color,'emissive':[float(x) for x in emissive],
                  'metallic':float(getattr(mat,'metallicFactor',0.2) or 0.0),
                  'roughness':float(getattr(mat,'roughnessFactor',0.6) or 0.6),
                  'pivot':pivot,'ring':ring,'innerRing':inner_ring,'textured':texture_index >= 0,'textureIndex':texture_index})
    vertex_base += len(pos); index_base += len(face)
with (out/'discovery.mesh').open('wb') as f:
    f.write(b'DSC1'); f.write(struct.pack('<II',len(vertices),len(indices)))
    for v in vertices: f.write(struct.pack('<8f',*v))
    for i in indices: f.write(struct.pack('<I',i))
(out/'discovery_parts.json').write_text(json.dumps({'format':'DSC1','vertexStrideFloats':8,'textureCount':len(textures),'parts':parts},indent=2)+'\\n')
print(f'Packed {len(parts)} parts, {vertex_base} vertices, {index_base//3} triangles')
