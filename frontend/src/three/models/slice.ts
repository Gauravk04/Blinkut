import { CylinderGeometry, Group, Mesh, MeshPhysicalMaterial } from 'three';
import { citrusFace } from './textures';

function slice(flesh: string, rind: string): Group {
  const side = new MeshPhysicalMaterial({ color: rind, roughness: 0.55 });
  const face = new MeshPhysicalMaterial({ map: citrusFace(flesh, rind), roughness: 0.3, clearcoat: 0.6 });
  const mesh = new Mesh(new CylinderGeometry(0.45, 0.45, 0.13, 48), [side, face, face]);
  mesh.rotation.x = Math.PI / 2;
  const group = new Group();
  group.add(mesh);
  return group;
}

export const orangeSlice = () => slice('#ffa62b', '#f57c00');
export const limeSlice = () => slice('#c7e86a', '#5f9a1f');
