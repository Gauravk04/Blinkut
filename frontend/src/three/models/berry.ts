import { Group, InstancedMesh, LatheGeometry, Mesh, MeshPhysicalMaterial, Object3D, SphereGeometry, SplineCurve, Vector2 } from 'three';
import { seeded } from './drops';
import { leaf } from './leaf';

const SEEDS = 70;

export function berry(): Group {
  const outline = new SplineCurve([
    [0, -0.6], [0.16, -0.52], [0.36, -0.24], [0.48, 0.1], [0.44, 0.34], [0.26, 0.46], [0, 0.44],
  ].map(([x, y]) => new Vector2(x, y))).getPoints(40);
  const skin = new MeshPhysicalMaterial({ color: '#e5243b', roughness: 0.3, clearcoat: 0.7 });
  const seeds = new InstancedMesh(
    new SphereGeometry(0.022, 8, 6), new MeshPhysicalMaterial({ color: '#ffd86b', roughness: 0.5 }), SEEDS);
  const random = seeded(3);
  const dummy = new Object3D();
  for (let i = 0; i < SEEDS; i++) {
    const at = outline[4 + Math.floor(random() * 28)];
    const angle = i * 2.399963; // the golden angle spreads them evenly
    dummy.position.set(Math.sin(angle) * at.x, at.y, Math.cos(angle) * at.x);
    dummy.scale.set(1, 1.4, 1);
    dummy.updateMatrix();
    seeds.setMatrixAt(i, dummy.matrix);
  }

  const group = new Group();
  group.add(new Mesh(new LatheGeometry(outline, 48), skin), seeds);
  for (let i = 0; i < 9; i++) {
    const angle = (i / 9) * Math.PI * 2;
    const crown = leaf('#3f8a2a');
    crown.scale.setScalar(0.34);
    crown.position.set(Math.sin(angle) * 0.17, 0.47, Math.cos(angle) * 0.17);
    crown.rotation.set(Math.PI / 2 - 0.25, angle, 0, 'YXZ');
    group.add(crown);
  }
  return group;
}
