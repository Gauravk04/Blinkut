import {
  CircleGeometry, Group, LatheGeometry, Mesh, MeshPhysicalMaterial, SphereGeometry, SplineCurve, Vector2, ShapeGeometry, Shape,
} from 'three';
import { berry } from './berry';
import { leaf } from './leaf';

export function strawberries(): Group {
  const group = new Group();
  ([[-0.62, -0.1, 0, 0.35, 1.5], [0.6, -0.2, 0.1, -0.4, 1.4], [0.02, 0.35, -0.35, 0.05, 1.65]] as const)
    .forEach(([x, y, z, tilt, size]) => {
      const one = berry();
      one.position.set(x, y, z);
      one.rotation.set(0.35, x * 2, tilt);
      one.scale.setScalar(size);
      group.add(one);
    });
  return group;
}

export function oranges(): Group {
  const skin = new MeshPhysicalMaterial({ color: '#ff9417', roughness: 0.55, clearcoat: 0.35 });
  const group = new Group();
  ([[-0.82, -0.3, 0, 0.8], [0.82, -0.3, -0.1, 0.82], [0, 0.9, -0.5, 0.78], [0.05, -0.62, 1.15, 0.66]] as const)
    .forEach(([x, y, z, radius]) => {
      const fruit = new Mesh(new SphereGeometry(radius, 48, 32), skin);
      fruit.position.set(x, y, z);
      group.add(fruit);
    });
  const top = leaf();
  top.position.set(0.3, 1.8, -0.45);
  top.rotation.z = -0.9;
  group.add(top);
  return group;
}

/** Cut in half, with the stone showing. */
export function avocado(): Group {
  const outline = new SplineCurve([
    [0, -1.35], [0.7, -1.2], [1, -0.65], [0.92, -0.05], [0.62, 0.55], [0.45, 1.05], [0.28, 1.32], [0, 1.4],
  ].map(([x, y]) => new Vector2(x, y))).getPoints(48);
  const skin = new Mesh(new LatheGeometry(outline, 64, Math.PI / 2, Math.PI),
    new MeshPhysicalMaterial({ color: '#34511f', roughness: 0.65 }));

  const face = (scale: number, colour: string, z: number) => {
    const shape = new Shape([...outline.map((p) => new Vector2(p.x, p.y)),
      ...outline.slice().reverse().map((p) => new Vector2(-p.x, p.y))]);
    const mesh = new Mesh(new ShapeGeometry(shape), new MeshPhysicalMaterial({ color: colour, roughness: 0.55 }));
    mesh.scale.setScalar(scale);
    mesh.position.z = z;
    return mesh;
  };
  const hollow = new Mesh(new CircleGeometry(0.56, 48), new MeshPhysicalMaterial({ color: '#c3d766', roughness: 0.6 }));
  hollow.position.set(0, -0.45, 0.012);
  const stone = new Mesh(new SphereGeometry(0.46, 48, 32),
    new MeshPhysicalMaterial({ color: '#8a5229', roughness: 0.3, clearcoat: 0.6 }));
  stone.position.set(0, -0.45, 0.02);
  stone.scale.z = 0.75;

  const group = new Group();
  group.add(skin, face(0.99, '#8fb33a', 0.002), face(0.86, '#e3e98a', 0.006), hollow, stone);
  return group;
}
