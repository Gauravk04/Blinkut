import { DoubleSide, Group, Mesh, MeshPhysicalMaterial, Shape, ShapeGeometry, TubeGeometry, LineCurve3, Vector3 } from 'three';

export function leaf(colour = '#4f9a2f'): Group {
  const shape = new Shape();
  shape.moveTo(0, -0.5);
  shape.quadraticCurveTo(0.42, -0.1, 0, 0.55);
  shape.quadraticCurveTo(-0.42, -0.1, 0, -0.5);
  const geometry = new ShapeGeometry(shape, 24);
  const position = geometry.getAttribute('position');
  for (let i = 0; i < position.count; i++) {
    // fold along the middle so it catches the light
    position.setZ(i, Math.abs(position.getX(i)) * 0.45 - position.getY(i) ** 2 * 0.18);
  }
  geometry.computeVertexNormals();
  const material = new MeshPhysicalMaterial({ color: colour, roughness: 0.5, side: DoubleSide });
  const stem = new TubeGeometry(new LineCurve3(new Vector3(0, -0.68, -0.08), new Vector3(0, -0.45, -0.04)), 4, 0.02, 6);

  const group = new Group();
  group.add(new Mesh(geometry, material), new Mesh(stem, material));
  return group;
}
