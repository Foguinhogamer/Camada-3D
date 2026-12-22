const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_buyer";
const BOB_UID = "bob_buyer";
const ADMIN_UID = "admin_seller";
const ADMIN_EMAIL = "alisonsinho1605@gmail.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validOrderPayload(userId, now) {
  return {
    userId,
    orderCode: "C3D-4821",
    customerName: "Maria Silva",
    customerPhone: "(11) 99999-8888",
    customerEmail: "maria@example.com",
    recipientEmail: ADMIN_EMAIL,
    deliveryType: "ENTREGA",
    address: "Rua das Impressoras, 42",
    cep: "01001-000",
    paymentMethod: "PIX",
    notes: "Embalar bem",
    items: [
      {
        productId: "vase_twist",
        productName: "Vaso Espiral Terracota",
        material: "PLA",
        colorName: "Terracota",
        colorHex: "#D95326",
        scaleLabel: "100% (18cm)",
        quantity: 2,
        unitPrice: 79.9,
      },
    ],
    subtotal: 159.8,
    shippingFee: 18.0,
    total: 177.8,
    status: "ENVIADO",
    emailDispatched: true,
    createdAt: now,
    updatedAt: now,
  };
}

function validProductPayload(ownerId, published, now) {
  return {
    ownerId,
    name: "Suporte Minimalista",
    sku: "C3D-SUP01",
    category: "SETUP",
    description: "Suporte reforçado impresso em PETG preto fosco.",
    price: 54.9,
    printTimeHours: 3.5,
    layerHeight: "0.20mm",
    materials: ["PETG", "PLA"],
    imageKey: "organizer",
    availableStock: true,
    published,
    featured: false,
    createdAt: now,
    updatedAt: now,
  };
}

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write orders, products, or settings", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 2000);
  await assertFails(db.collection("orders").get());
  await assertFails(db.collection("orders").doc("ord_1").set(validOrderPayload(ALICE_UID, now)));
  await assertFails(db.collection("products").where("published", "==", true).get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("settings").doc("store").get());
});

test("Order lifecycle: buyer creates, reads own query, cancels; cross-user blocked", async () => {
  const now = new Date(Date.now() - 5000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@test.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@test.com", email_verified: true }).firestore();

  await assertSucceeds(aliceDb.collection("orders").doc("ord_alice").set(validOrderPayload(ALICE_UID, now)));

  // Reject ghost field / @DocumentId id injection / future timestamp
  await assertFails(
    aliceDb.collection("orders").doc("ord_ghost").set({
      ...validOrderPayload(ALICE_UID, now),
      id: "ord_ghost",
    })
  );
  await assertFails(
    aliceDb.collection("orders").doc("ord_future").set(validOrderPayload(ALICE_UID, new Date(Date.now() + 60000)))
  );

  // Scoped query succeeds; unfiltered query fails for non-admin
  await assertSucceeds(aliceDb.collection("orders").where("userId", "==", ALICE_UID).get());
  await assertFails(aliceDb.collection("orders").get());

  // Cross-user read & update denied
  await assertFails(bobDb.collection("orders").doc("ord_alice").get());
  await assertFails(bobDb.collection("orders").doc("ord_alice").update({ status: "CANCELADO", updatedAt: now }));

  // Owner updates emailDispatched then cancels
  await assertSucceeds(
    aliceDb.collection("orders").doc("ord_alice").update({
      emailDispatched: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("orders").doc("ord_alice").update({
      status: "CANCELADO",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Terminal state lock: owner cannot reopen CANCELADO order
  await assertFails(
    aliceDb.collection("orders").doc("ord_alice").update({
      status: "ENVIADO",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Verified store admin can list and advance all orders; spoofed unverified email denied", async () => {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("orders").doc("ord_1").set(validOrderPayload(ALICE_UID, now));
  });

  const spoofDb = testEnv.authenticatedContext("spoof_uid", { email: ADMIN_EMAIL, email_verified: false }).firestore();
  await assertFails(spoofDb.collection("orders").get());
  await assertFails(spoofDb.collection("orders").doc("ord_1").get());

  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  await assertSucceeds(adminDb.collection("orders").get());
  await assertSucceeds(
    adminDb.collection("orders").doc("ord_1").update({
      status: "EM_IMPRESSAO",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Products: normal user can only create unpublished drafts; admin publishes", async () => {
  const now = new Date(Date.now() - 5000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@test.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@test.com", email_verified: true }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();

  // Normal user cannot publish directly
  await assertFails(aliceDb.collection("products").doc("prod_bad").set(validProductPayload(ALICE_UID, true, now)));

  // Normal user creates own draft and queries own drafts
  await assertSucceeds(aliceDb.collection("products").doc("prod_draft").set(validProductPayload(ALICE_UID, false, now)));
  await assertSucceeds(aliceDb.collection("products").where("ownerId", "==", ALICE_UID).get());
  await assertFails(bobDb.collection("products").doc("prod_draft").get());

  // Owner cannot self-publish via update
  await assertFails(
    aliceDb.collection("products").doc("prod_draft").update({ published: true, updatedAt: new Date(Date.now() - 500) })
  );

  // Admin publishes a product visible to published == true query
  await assertSucceeds(adminDb.collection("products").doc("prod_pub").set(validProductPayload(ADMIN_UID, true, now)));
  await assertSucceeds(bobDb.collection("products").where("published", "==", true).get());
  await assertFails(bobDb.collection("products").doc("prod_pub").update({ price: 1.0, updatedAt: new Date(Date.now() - 500) }));
});

test("StoreConfig is isolated to owner and verified admin", async () => {
  const now = new Date(Date.now() - 5000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("store").set({
      userId: ALICE_UID,
      storeName: "Camada 3D",
      sellerEmail: ADMIN_EMAIL,
      whatsapp: "11999998888",
      pixKey: "alisonsinho1605@gmail.com",
      pickupAddress: "Centro",
      shippingFee: 18.0,
      updatedAt: now,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("store").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("store").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("store").update({
      sellerEmail: "attacker@evil.com",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
