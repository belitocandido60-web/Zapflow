const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_user_1";
const BOB_UID = "bob_user_2";
const ADMIN_UID = "owner_admin_uid";
const ADMIN_EMAIL = "belitocandido60@gmail.com";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

const pastDate = () => new Date(Date.now() - 5000);
const futureDate = () => new Date(Date.now() + 60000);

function validUserPayload(uid, email = "alice@example.com") {
  const now = pastDate();
  return {
    userId: uid,
    email,
    displayName: "Alice Silva",
    phoneNumber: "+5511999998888",
    role: "user",
    accountStatus: "active",
    emailVerifiedFlag: true,
    emailVerifiedNoticeSent: false,
    createdAt: now,
    updatedAt: now,
  };
}

test("Unauthenticated users cannot read or write any user data", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").get());
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID)));
});

test("User can create own active 'user' profile, update allowed fields, but cannot escalate role or self-reactivate", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();

  // Create succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID)));

  // Shadow field injection fails
  await assertFails(
    aliceDb.collection("users").doc("alice_shadow").set({
      ...validUserPayload("alice_shadow"),
      isVerified: true,
    })
  );

  // Self-assigned admin role on create fails
  await assertFails(
    testEnv.authenticatedContext("hacker_1").firestore().collection("users").doc("hacker_1").set({
      ...validUserPayload("hacker_1"),
      role: "admin",
    })
  );

  // Updating displayName & phoneNumber succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice S.",
      phoneNumber: "+5511988887777",
      updatedAt: pastDate(),
    })
  );

  // User cannot alter own accountStatus or role
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      accountStatus: "restricted",
      updatedAt: pastDate(),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      role: "admin",
      updatedAt: pastDate(),
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Future Alice",
      updatedAt: futureDate(),
    })
  );
});

test("Non-admin user cannot list users or read another user's profile (PII protection)", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(BOB_UID).set(validUserPayload(BOB_UID, "bob@example.com"));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  await assertFails(aliceDb.collection("users").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
});

test("Admin email must have email_verified == true (Email Spoofing test)", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID));
  });

  // Spoofed unverified admin email MUST fail
  const spoofDb = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();
  await assertFails(spoofDb.collection("users").get());
  await assertFails(
    spoofDb.collection("users").doc(ALICE_UID).update({
      accountStatus: "restricted",
      updatedAt: pastDate(),
    })
  );

  // Verified owner admin email SUCCEEDS
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  await assertSucceeds(adminDb.collection("users").get());
  await assertSucceeds(
    adminDb.collection("users").doc(ALICE_UID).update({
      accountStatus: "restricted",
      restrictionReason: "Uso indevido",
      updatedAt: pastDate(),
    })
  );
});

test("Owner can manage agent settings, knowledge base, conversations, messages, and analyst chats; others cannot", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate();

  // Agent settings
  const settingsRef = aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("agent");
  await assertSucceeds(
    settingsRef.set({
      userId: ALICE_UID,
      agentName: "Sofia AI",
      businessName: "Clínica Bela",
      tone: "Consultivo",
      language: "pt-BR",
      systemPrompt: "Você atende leads no WhatsApp com cordialidade.",
      greetingMessage: "Olá! Como posso ajudar hoje?",
      qualificationCriteria: "Interesse, orçamento e prazo.",
      fallbackMessage: "Vou chamar um especialista.",
      autoReplyActive: true,
      whatsappNumber: "+5511999990000",
      whatsappStatus: "pairing",
      whatsappConnectionMode: "qr",
      whatsappBridgeUrl: "",
      whatsappPairingCode: "ABCD-1234",
      aiProvider: "firebase_gemini",
      aiModelName: "gemini-4-hydrogen",
      aiCustomEndpoint: "",
      aiApiKeyMask: "",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(settingsRef.update({ autoReplyActive: false, updatedAt: pastDate() }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("agent").get());

  // Knowledge base
  const kbRef = aliceDb.collection("users").doc(ALICE_UID).collection("knowledge").doc("kb_1");
  await assertSucceeds(
    kbRef.set({
      userId: ALICE_UID,
      title: "Tabela de Preços",
      category: "Preços",
      content: "Plano Mensal R$ 197, Plano Pro R$ 397.",
      enabled: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("knowledge").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("knowledge").get());

  // Conversation + Messages
  const convRef = aliceDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1");
  await assertSucceeds(
    convRef.set({
      userId: ALICE_UID,
      contactName: "Carlos Mendes",
      contactPhone: "+5511977776666",
      lastMessage: "Quero saber os valores do plano Pro",
      leadStatus: "qualifying",
      leadScore: 72,
      leadSummary: "Interessado no plano Pro para equipe de 5 pessoas.",
      aiAutoReply: true,
      unreadCount: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  const msgRef = convRef.collection("messages").doc("msg_1");
  await assertSucceeds(
    msgRef.set({
      userId: ALICE_UID,
      conversationId: "conv_1",
      sender: "contact",
      body: "Quero saber os valores do plano Pro",
      deliveryStatus: "delivered",
      createdAt: now,
    })
  );
  await assertSucceeds(msgRef.update({ deliveryStatus: "read" }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").get());

  // Analyst chat
  const chatRef = aliceDb.collection("users").doc(ALICE_UID).collection("analystChats").doc("chat_1");
  await assertSucceeds(
    chatRef.set({
      userId: ALICE_UID,
      role: "user",
      content: "Quais leads foram qualificados hoje?",
      createdAt: now,
    })
  );
  await assertFails(chatRef.update({ content: "tampered" }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("analystChats").get());
});
