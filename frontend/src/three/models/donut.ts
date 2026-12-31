import {
  BufferGeometry, CapsuleGeometry, Color, Float32BufferAttribute, Group, InstancedMesh, Mesh, MeshPhysicalMaterial,
  Object3D, TorusGeometry, Vector3,
} from 'three';
import { seeded } from './drops';

const RING = 1.12;
const TUBE = 0.52;
const ICING = 0.575;
const SPRINKLES = 170;
const COLOURS = ['#ffffff', '#ffd447', '#59c3ff', '#8fd14f', '#ff5c8a'];

/** A point on the ring: u goes round the donut, v round the tube, with v = 90 degrees on top. */
const point = (u: number, v: number, tube: number) => new Vector3(
  (RING + tube * Math.cos(v)) * Math.cos(u), (RING + tube * Math.cos(v)) * Math.sin(u), tube * Math.sin(v));

/** The top half of the tube, with a wavy edge. */
function icing(): BufferGeometry {
  const around = 160;
  const across = 32;
  const vertices: number[] = [];
  const faces: number[] = [];
  for (let i = 0; i <= around; i++) {
    const u = (i / around) * Math.PI * 2;
    const drip = 0.16 * Math.sin(u * 7) + 0.09 * Math.sin(u * 13 + 1);
    const from = -0.12 - drip;
    const to = Math.PI + 0.12 + drip;
    for (let j = 0; j <= across; j++) {
      vertices.push(...point(u, from + ((to - from) * j) / across, ICING).toArray());
    }
  }
  for (let i = 0; i < around; i++) {
    for (let j = 0; j < across; j++) {
      const a = i * (across + 1) + j;
      const b = a + across + 1;
      faces.push(a, b, a + 1, b, b + 1, a + 1);
    }
  }
  const geometry = new BufferGeometry();
  geometry.setAttribute('position', new Float32BufferAttribute(vertices, 3));
  geometry.setIndex(faces);
  geometry.computeVertexNormals();
  return geometry;
}

export function donut(): Group {
  const dough = new MeshPhysicalMaterial({ color: '#d9994f', roughness: 0.78 });
  const glaze = new MeshPhysicalMaterial({ color: '#ff6fa8', roughness: 0.2, clearcoat: 1 });

  const sprinkles = new InstancedMesh(
    new CapsuleGeometry(0.022, 0.11, 3, 8), new MeshPhysicalMaterial({ roughness: 0.35 }), SPRINKLES);
  const random = seeded(11);
  const dummy = new Object3D();
  const up = new Vector3(0, 1, 0);
  for (let i = 0; i < SPRINKLES; i++) {
    const u = random() * Math.PI * 2;
    const v = 0.35 + random() * (Math.PI - 0.7);
    const normal = point(u, v, 1).sub(point(u, v, 0)).normalize();
    const tangent = new Vector3(random() - 0.5, random() - 0.5, random() - 0.5).cross(normal).normalize();
    dummy.position.copy(point(u, v, ICING + 0.018));
    dummy.quaternion.setFromUnitVectors(up, tangent);
    dummy.updateMatrix();
    sprinkles.setMatrixAt(i, dummy.matrix);
    sprinkles.setColorAt(i, new Color(COLOURS[i % COLOURS.length]));
  }

  const tilted = new Group();
  tilted.add(new Mesh(new TorusGeometry(RING, TUBE, 48, 128), dough), new Mesh(icing(), glaze), sprinkles);
  tilted.rotation.x = -0.55;
  const group = new Group();
  group.add(tilted);
  return group;
}
