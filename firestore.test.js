const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const { createRequire } = require("node:module");

const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require("@firebase/rules-unit-testing");

const rutRequire = createRequire(require.resolve("@firebase/rules-unit-testing"));
const {
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  addDoc,
  collection,
  getDocs,
  query,
  orderBy,
  limit,
  serverTimestamp,
  Timestamp,
} = rutRequire("firebase/firestore");

const PROJECT_ID = "gen-lang-client-0641169743";
const EMULATOR_HOST = "127.0.0.1";
const EMULATOR_PORT = 8085;
const DATABASE_ID = "ai-studio-android-brazilen-a8fb8910-bd78-4e9f-aa60-477aee991190";

let testEnv;

function validSession(uid, overrides = {}) {
  return {
    userId: uid,
    activeTab: "OVERVIEW",
    mapMode: "MAPLIBRE_3_LAYERS",
    mapBasemap: "MAP",
    selectedHubId: "ribeirao_preto",
    selectedOimLayer: "OIL_GAS",
    showOpenInfraMap: true,
    showEnergyDataBr: true,
    showMexPlanning: false,
    telemetryOptIn: false,
    checkedChecklistIds: ["sigel_sync"],
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
    ...overrides,
  };
}

function validTelemetryEvent(uid, overrides = {}) {
  return {
    userId: uid,
    category: "NAVIGATION",
    actionKey: "tab:MAP",
    detail: "Aba aberta pelo usuário",
    hasError: false,
    latencyMs: 120,
    createdAt: serverTimestamp(),
    ...overrides,
  };
}

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      databaseId: DATABASE_ID,
      rules: fs.readFileSync("firestore.rules", "utf8"),
      host: EMULATOR_HOST,
      port: EMULATOR_PORT,
    },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

after(async () => {
  await testEnv.cleanup();
});

test("unauthenticated access is denied for session and telemetry", async () => {
  const unauthedDb = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  await assertFails(getDoc(doc(unauthedDb, "users", "alice")));
  await assertFails(setDoc(doc(unauthedDb, "users", "alice"), validSession("alice")));
  await assertFails(getDocs(collection(unauthedDb, "users")));
  await assertFails(
    addDoc(collection(unauthedDb, "users", "alice", "telemetryEvents"), validTelemetryEvent("alice"))
  );
  await assertFails(getDocs(collection(unauthedDb, "users", "alice", "telemetryEvents")));
});

test("owner can create, read, partially update, and delete session", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore(DATABASE_ID);
  const ref = doc(aliceDb, "users", "alice");

  await assertSucceeds(setDoc(ref, validSession("alice")));
  await assertSucceeds(getDoc(ref));
  await assertSucceeds(
    updateDoc(ref, {
      activeTab: "MAP",
      mapMode: "SIN_ONS",
      telemetryOptIn: true,
      selectedHubId: "barueri",
      updatedAt: serverTimestamp(),
    })
  );
  await assertSucceeds(deleteDoc(ref));
});

test("owner cannot list /users root collection or access another user session", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await setDoc(doc(db, "users", "bob"), validSession("bob"));
  });

  const aliceDb = testEnv.authenticatedContext("alice").firestore(DATABASE_ID);
  await assertFails(getDocs(collection(aliceDb, "users")));
  await assertFails(getDoc(doc(aliceDb, "users", "bob")));
  await assertFails(
    updateDoc(doc(aliceDb, "users", "bob"), { activeTab: "DATA", updatedAt: serverTimestamp() })
  );
  await assertFails(deleteDoc(doc(aliceDb, "users", "bob")));
});

test("session validation rejects invalid enum, ghost field, @DocumentId id, immutable edits, future timestamp, oversized checklist", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore(DATABASE_ID);
  const ref = doc(aliceDb, "users", "alice");

  await assertFails(setDoc(ref, validSession("alice", { activeTab: "UNKNOWN" })));
  await assertFails(setDoc(ref, validSession("alice", { userId: "bob" })));
  await assertFails(setDoc(ref, validSession("alice", { ghost: true })));
  await assertFails(setDoc(ref, validSession("alice", { id: "alice" })));
  await assertFails(setDoc(ref, validSession("alice", { selectedOimLayer: "GAS" })));
  await assertFails(
    setDoc(
      ref,
      validSession("alice", {
        checkedChecklistIds: Array.from({ length: 31 }, (_, i) => `item_${i}`),
      })
    )
  );
  const futureDate = new Date(Date.now() + 60 * 60 * 1000);
  await assertFails(setDoc(ref, validSession("alice", { updatedAt: Timestamp.fromDate(futureDate) })));

  // Valid create, then test immutable field modification on update
  await assertSucceeds(setDoc(ref, validSession("alice")));
  await assertFails(updateDoc(ref, { userId: "bob", updatedAt: serverTimestamp() }));
  await assertFails(updateDoc(ref, { createdAt: Timestamp.fromMillis(1000), updatedAt: serverTimestamp() }));
  await assertFails(updateDoc(ref, { extraField: "no", updatedAt: serverTimestamp() }));
});

test("telemetry events are append-only, owner-scoped, listable, deletable, and validated", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore(DATABASE_ID);
  const bobDb = testEnv.authenticatedContext("bob").firestore(DATABASE_ID);
  const eventsCol = collection(aliceDb, "users", "alice", "telemetryEvents");

  const docRef = await assertSucceeds(addDoc(eventsCol, validTelemetryEvent("alice")));
  await assertSucceeds(
    addDoc(eventsCol, validTelemetryEvent("alice", { latencyMs: null, hasError: true, category: "NETWORK" }))
  );

  // Valid list query mirroring repository
  await assertSucceeds(getDocs(query(eventsCol, orderBy("createdAt", "desc"), limit(50))));

  // Immutable update forbidden
  await assertFails(updateDoc(docRef, { detail: "tampered" }));

  // Cross-user access denied
  await assertFails(getDocs(collection(bobDb, "users", "alice", "telemetryEvents")));
  await assertFails(
    addDoc(collection(bobDb, "users", "alice", "telemetryEvents"), validTelemetryEvent("alice"))
  );
  await assertFails(deleteDoc(doc(bobDb, "users", "alice", "telemetryEvents", docRef.id)));

  // Schema violations rejected
  await assertFails(addDoc(eventsCol, validTelemetryEvent("alice", { actionKey: "" })));
  await assertFails(addDoc(eventsCol, validTelemetryEvent("alice", { actionKey: "x".repeat(65) })));
  await assertFails(addDoc(eventsCol, validTelemetryEvent("alice", { detail: "x".repeat(241) })));
  await assertFails(addDoc(eventsCol, validTelemetryEvent("alice", { latencyMs: -1 })));
  await assertFails(addDoc(eventsCol, validTelemetryEvent("alice", { latencyMs: 600001 })));
  await assertFails(addDoc(eventsCol, validTelemetryEvent("alice", { category: "BAD" })));
  await assertFails(addDoc(eventsCol, validTelemetryEvent("alice", { extra: 1 })));
  await assertFails(addDoc(eventsCol, validTelemetryEvent("alice", { userId: "bob" })));

  // Owner can delete their own telemetry event
  await assertSucceeds(deleteDoc(docRef));
});
