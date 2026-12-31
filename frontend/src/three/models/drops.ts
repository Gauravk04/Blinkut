import { InstancedMesh, MeshPhysicalMaterial, Object3D, SphereGeometry } from 'three';

/** Repeatable randomness, so the models look the same on every visit and in the still pictures. */
export function seeded(seed: number): () => number {
  let state = seed;
  return () => {
    state = (state * 16807) % 2147483647;
    return (state - 1) / 2147483646;
  };
}

/** Water drops on a round surface of the given radius. */
export function drops(radius: number, from: number, to: number, count: number): InstancedMesh {
  const random = seeded(7);
  const material = new MeshPhysicalMaterial({
    color: '#ffffff', transparent: true, opacity: 0.45, roughness: 0.02, clearcoat: 1, depthWrite: false,
  });
  const mesh = new InstancedMesh(new SphereGeometry(1, 10, 8), material, count);
  const dummy = new Object3D();
  for (let i = 0; i < count; i++) {
    const angle = random() * Math.PI * 2;
    const size = 0.008 + random() ** 3 * 0.04;
    dummy.position.set(Math.sin(angle) * radius, from + random() * (to - from), Math.cos(angle) * radius);
    dummy.rotation.set(0, angle, 0);
    dummy.scale.set(size, size * 1.25, size * 0.45);
    dummy.updateMatrix();
    mesh.setMatrixAt(i, dummy.matrix);
  }
  return mesh;
}
