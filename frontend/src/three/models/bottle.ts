import { CylinderGeometry, Group, LatheGeometry, Mesh, MeshPhysicalMaterial, SplineCurve, Vector2, Vector3 } from 'three';
import { drops } from './drops';
import { bottleLabel } from './textures';

export function bottle(): Group {
  const outline = new SplineCurve([
    [0, -1.95], [0.7, -1.95], [0.9, -1.86], [0.95, -1.6], [0.95, -0.5], [0.95, 0.35], [0.9, 0.7],
    [0.62, 1.05], [0.42, 1.3], [0.4, 1.55],
  ].map(([x, y]) => new Vector2(x, y))).getPoints(90);
  const juice = new MeshPhysicalMaterial({ color: '#9fce2f', roughness: 0.12, clearcoat: 1 });
  const label = new MeshPhysicalMaterial({ map: bottleLabel(), roughness: 0.45 });
  const capColour = new MeshPhysicalMaterial({ color: '#2f6b1f', roughness: 0.4, clearcoat: 0.4 });

  const capGeometry = new CylinderGeometry(0.45, 0.45, 0.38, 128, 1);
  const position = capGeometry.getAttribute('position');
  const vertex = new Vector3();
  for (let i = 0; i < position.count; i++) {
    vertex.fromBufferAttribute(position, i);
    const radius = Math.hypot(vertex.x, vertex.z);
    if (radius > 0.4) {
      const rib = 1 + Math.sin(Math.atan2(vertex.z, vertex.x) * 36) * 0.025;
      position.setXYZ(i, vertex.x * rib, vertex.y, vertex.z * rib);
    }
  }
  capGeometry.computeVertexNormals();
  const cap = new Mesh(capGeometry, capColour);
  cap.position.y = 1.71;

  const band = [new Vector2(0.958, -1.24), new Vector2(0.958, 0.23)];
  const group = new Group();
  group.add(
    new Mesh(new LatheGeometry(outline, 96), juice),
    new Mesh(new LatheGeometry(band, 96, -Math.PI / 2), label),
    cap,
    drops(0.962, -1.6, 0.6, 260),
  );
  return group;
}
