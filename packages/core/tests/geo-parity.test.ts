import { describe, expect, it } from 'vitest';
import cases from '../../contracts/fixtures/domain-cases.json';
import { haversineMeters } from '../src/index.js';

// Paridad con Android (ADR 009 §4, H6): los mismos casos los ejecuta
// `DomainParityTest` en apps/android. Movido de apps/bot al archivar el bot
// (ADR 010): el bot no redondeaba; Android redondea al metro.
describe('haversineMeters (casos compartidos con Android)', () => {
  for (const c of cases.haversineMeters) {
    it(c.name, () => {
      const [lat1, lon1] = c.from;
      const [lat2, lon2] = c.to;
      expect(Math.round(haversineMeters(lat1, lon1, lat2, lon2))).toBe(
        c.expectedMeters
      );
    });
  }
});
