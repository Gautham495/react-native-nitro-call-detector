import { NitroModules } from 'react-native-nitro-modules';
import type { NitroCallDetector } from './specs/NitroCallDetector.nitro';

/**
 * The singleton call detector instance.
 *
 * The Nitro HybridObject is registered under the name `NitroCallDetector`
 * (matches `nitro.json`), but re-exported here as `CallDetector` for a
 * cleaner API in host apps.
 */
export const CallDetector =
  NitroModules.createHybridObject<NitroCallDetector>('NitroCallDetector');

export type {
  NitroCallDetector,
  CallInfo,
  CallState,
  CallType,
} from './specs/NitroCallDetector.nitro';
