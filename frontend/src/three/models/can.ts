import { Group, LatheGeometry, Mesh, MeshPhysicalMaterial, Vector2 } from 'three';
import { drops } from './drops';
import { canLabel } from './textures';

const profile = (points: [number, number][]) => points.map(([radius, height]) => new Vector2(radius, height));

export function can(): Group {
  const metal = new MeshPhysicalMaterial({ color: '#d8dade', metalness: 1, roughness: 0.28 });
  const label = new MeshPhysicalMaterial({ map: canLabel(), clearcoat: 0.8, roughness: 0.3 });
  const base = profile([[0, -1.93], [0.62, -1.9], [0.74, -1.95], [0.8, -1.9], [0.97, -1.66], [1, -1.6]]);
  const lid = profile([[1, 1.5], [0.98, 1.58], [0.86, 1.76], [0.84, 1.8], [0.88, 1.84], [0.88, 1.9],
    [0.84, 1.92], [0.8, 1.88], [0.77, 1.78], [0.7, 1.78], [0, 1.8]]);

  const group = new Group();
  group.add(
    new Mesh(new LatheGeometry(base, 96), metal),
    // starting at -90 degrees turns the middle of the label art to the camera
    new Mesh(new LatheGeometry(profile([[1, -1.6], [1, 1.5]]), 96, -Math.PI / 2), label),
    new Mesh(new LatheGeometry(lid, 96), metal),
    drops(1.005, -1.5, 1.4, 320),
  );
  return group;
}
