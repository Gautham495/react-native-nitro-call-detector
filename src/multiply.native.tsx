import { NitroModules } from 'react-native-nitro-modules';
import type { NitroCallDetector } from './NitroCallDetector.nitro';

const NitroCallDetectorHybridObject =
  NitroModules.createHybridObject<NitroCallDetector>('NitroCallDetector');

export function multiply(a: number, b: number): number {
  return NitroCallDetectorHybridObject.multiply(a, b);
}
