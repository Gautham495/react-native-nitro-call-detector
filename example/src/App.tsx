import { useEffect, useMemo, useRef, useState } from 'react';
import {
  Button,
  PermissionsAndroid,
  Platform,
  ScrollView,
  StyleSheet,
  Text,
  View,
} from 'react-native';
import { CallDetector, type CallInfo } from 'react-native-nitro-call-detector';

/**
 * Reference example.
 *
 * PSTN-only. Requests READ_PHONE_STATE via React Native's own
 * PermissionsAndroid, then kicks the native backend with
 * `refreshPermissions()`. No InCallService — no VoIP events.
 *
 * If you want VoIP too, follow docs/android-setup.md to declare the
 * InCallService in your app manifest. This example intentionally does
 * NOT — the whole point is to show the safe, opt-in-nothing default.
 */
export default function App() {
  const [hasPermissions, setHasPermissions] = useState(false);
  const [active, setActive] = useState<CallInfo[]>([]);
  const [log, setLog] = useState<CallInfo[]>([]);
  const logRef = useRef<CallInfo[]>([]);

  useEffect(() => {
    setHasPermissions(CallDetector.hasRequiredPermissions());
    setActive(CallDetector.getActiveCalls());

    const unsubscribe = CallDetector.addCallListener((call) => {
      logRef.current = [call, ...logRef.current].slice(0, 100);
      setLog(logRef.current);
      setActive(CallDetector.getActiveCalls());
    });

    return unsubscribe;
  }, []);

  const requestPhoneState = async () => {
    if (Platform.OS !== 'android') {
      setHasPermissions(true);
      return;
    }
    const result = await PermissionsAndroid.request(
      PermissionsAndroid.PERMISSIONS.READ_PHONE_STATE,
      {
        title: 'Call detection',
        message:
          'Detects incoming and outgoing phone calls to trigger note-taking.',
        buttonPositive: 'OK',
      }
    );
    if (result === PermissionsAndroid.RESULTS.GRANTED) {
      CallDetector.refreshPermissions();
      setHasPermissions(true);
    }
  };

  return (
    <View style={styles.safe}>
      <ScrollView contentContainerStyle={styles.container}>
        <Text style={styles.h1}>Nitro Call Detector</Text>
        <Text style={styles.h2}>PSTN-only default · SHINE AI trigger</Text>

        <Section title="Permissions">
          <Row label="Runtime granted" value={hasPermissions ? 'yes' : 'no'} />
          {!hasPermissions ? (
            <View style={styles.button}>
              <Button
                title="Request READ_PHONE_STATE"
                onPress={requestPhoneState}
              />
            </View>
          ) : null}
        </Section>

        <Section title={`Active calls (${active.length})`}>
          {active.length === 0 ? (
            <Text style={styles.muted}>Not on a call. Try dialing in.</Text>
          ) : (
            active.map((call) => <CallCard key={call.id} call={call} />)
          )}
        </Section>

        <Section title={`Event log (${log.length})`}>
          {log.length === 0 ? (
            <Text style={styles.muted}>No events yet.</Text>
          ) : (
            log.map((call, i) => (
              <Text key={`${call.id}-${i}`} style={styles.event}>
                {formatEvent(call)}
              </Text>
            ))
          )}
        </Section>
      </ScrollView>
    </View>
  );
}

function CallCard({ call }: { call: CallInfo }) {
  const badge = useMemo(() => routeBadge(call), [call]);
  return (
    <View style={styles.card}>
      <Text style={styles.cardTitle}>{badge}</Text>
      <Row label="State" value={call.state} />
      <Row label="Type" value={call.type} />
      {call.sourceApp ? (
        <Row label="Source app" value={call.sourceApp} />
      ) : null}
      {call.remoteHandle ? (
        <Row label="Remote" value={call.remoteHandle} />
      ) : null}
      <Row
        label="Started"
        value={new Date(call.startedAt).toLocaleTimeString()}
      />
      {call.connectedAt ? (
        <Row
          label="Connected"
          value={new Date(call.connectedAt).toLocaleTimeString()}
        />
      ) : null}
    </View>
  );
}

function Section({
  title,
  children,
}: {
  title: string;
  children: React.ReactNode;
}) {
  return (
    <View style={styles.section}>
      <Text style={styles.sectionTitle}>{title}</Text>
      {children}
    </View>
  );
}

function Row({ label, value }: { label: string; value: string }) {
  return (
    <View style={styles.row}>
      <Text style={styles.rowLabel}>{label}</Text>
      <Text style={styles.rowValue}>{value}</Text>
    </View>
  );
}

function routeBadge(call: CallInfo): string {
  switch (call.sourceApp) {
    case 'us.zoom.videomeetings':
      return 'Zoom';
    case 'com.microsoft.teams':
      return 'Microsoft Teams';
    case 'com.google.android.apps.tachyon':
      return 'Google Meet';
    case 'net.whatsapp.WhatsApp':
      return 'WhatsApp';
    case 'org.thoughtcrime.securesms':
      return 'Signal';
    case 'org.telegram.messenger':
      return 'Telegram';
    default:
      if (call.type === 'pstn') return 'Phone call';
      if (call.type === 'voip') return call.sourceApp ?? 'VoIP';
      return 'Call';
  }
}

function formatEvent(call: CallInfo): string {
  const parts = [call.state.padEnd(12), call.type.padEnd(8)];
  if (call.sourceApp) parts.push(call.sourceApp);
  if (call.remoteHandle) parts.push(call.remoteHandle);
  return parts.join(' · ');
}

const styles = StyleSheet.create({
  safe: { flex: 1, backgroundColor: '#0b0b0e', paddingTop: 50 },
  container: { padding: 20, paddingBottom: 40 },
  h1: { fontSize: 26, fontWeight: '700', color: '#fff' },
  h2: { fontSize: 13, color: '#8a8a95', marginBottom: 24 },
  section: { marginBottom: 28 },
  sectionTitle: {
    fontSize: 12,
    fontWeight: '700',
    letterSpacing: 1,
    textTransform: 'uppercase',
    color: '#8a8a95',
    marginBottom: 10,
  },
  muted: { color: '#5c5c66', fontStyle: 'italic' },
  card: {
    backgroundColor: '#17171d',
    borderRadius: 12,
    padding: 16,
    marginBottom: 10,
  },
  cardTitle: {
    fontSize: 18,
    fontWeight: '600',
    color: '#fff',
    marginBottom: 12,
  },
  row: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    paddingVertical: 4,
  },
  rowLabel: { color: '#8a8a95', fontSize: 13 },
  rowValue: {
    color: '#e6e6ea',
    fontSize: 13,
    fontFamily: Platform.select({ ios: 'Menlo', android: 'monospace' }),
  },
  button: { marginTop: 10 },
  event: {
    color: '#c8c8d0',
    fontFamily: Platform.select({ ios: 'Menlo', android: 'monospace' }),
    fontSize: 11,
    marginVertical: 1,
  },
});
