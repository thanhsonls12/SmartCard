import type { SchemaObject } from '@nestjs/swagger';

const dateTime: SchemaObject = { type: 'string', format: 'date-time', example: '2026-12-03T10:30:00.000Z' };
const uuid: SchemaObject = { type: 'string', format: 'uuid', example: '00000000-0000-4000-8000-000000000001' };
const hex = (length: number, example: string): SchemaObject => ({
  type: 'string',
  pattern: `^[0-9a-fA-F]{${length}}$`,
  minLength: length,
  maxLength: length,
  example,
});
const signature = {
  type: 'string',
  pattern: '^(?:[0-9a-fA-F]{2}){8,72}$',
  description: 'DER-encoded ECDSA signature in hex (8..72 bytes), produced by the card for this challenge.',
  example: '30440220010101010101010101010101010101010101010101010101010101010101010102200101010101010101010101010101010101010101010101010101010101010101',
} satisfies SchemaObject;
const cardId = hex(16, '0102030405060708');
const sessionId = uuid;
const operationId = uuid;
const challengeId = uuid;
const publicKey = hex(130, '04' + '6b17d1f2e12c4247f8bce6e563a440f2' + '77037d812deb33a0f4a13945d898c296' + '4fe342e2fe1a7f9b8ee7eb4a7c0f9e162bce33576b315ececbb6406837bf51f5');
const grantPayload = '01' + '0102030405060708' + '00000001' + '01' + '0001' + '0001' + '00'.repeat(16);

export const apiSchemas = {
  error: {
    type: 'object',
    properties: {
      statusCode: { type: 'integer', example: 400 },
      message: { oneOf: [{ type: 'string', example: 'invalid request' }, { type: 'array', items: { type: 'string' } }] },
      error: { type: 'string', example: 'Bad Request' },
    },
    required: ['statusCode', 'message'],
  } satisfies SchemaObject,
  staffLoginRequest: {
    type: 'object', required: ['username', 'password'],
    properties: {
      username: { type: 'string', minLength: 1, maxLength: 64, example: 'demo.staff' },
      password: { type: 'string', minLength: 1, maxLength: 256, format: 'password', writeOnly: true, description: 'Enter the password for your local Staff account. Maximum 256 UTF-8 bytes; no credential is supplied in examples.' },
    },
  } satisfies SchemaObject,
  staffLoginResponse: {
    type: 'object', required: ['token', 'staff', 'expiresAt'],
    properties: {
      token: { type: 'string', pattern: '^[A-Za-z0-9_-]{43}$', readOnly: true, description: 'Opaque Staff session token. Use as a Bearer credential; not a JWT. No real token is included in this document.' },
      staff: { type: 'object', properties: {
        staffCode: { type: 'string', example: 'STF001' }, username: { type: 'string', example: 'demo.staff' },
        displayName: { type: 'string', example: 'Demo Staff' },
      }, required: ['staffCode', 'username', 'displayName'] },
      expiresAt: dateTime,
    },
  } satisfies SchemaObject,
  staff: { type: 'object', properties: {
    staffCode: { type: 'string', example: 'STF001' }, username: { type: 'string', example: 'demo.staff' },
    displayName: { type: 'string', example: 'Demo Staff' }, expiresAt: dateTime,
  }, required: ['staffCode', 'username', 'displayName', 'expiresAt'] } satisfies SchemaObject,
  auditStartRequest: { type: 'object', required: ['action'], properties: {
    action: { type: 'string', enum: ['PERSONALIZE', 'ENROLLMENT', 'GRANT', 'PHOTO_UPLOAD', 'PHOTO_REPLACE', 'UNBLOCK', 'PROFILE_SAVE', 'PROFILE_REOPEN', 'PROFILE_REPLACE', 'RECONCILE'], example: 'ENROLLMENT' },
    cardId: { ...cardId, nullable: true }, expectedPayload: { ...hex(68, grantPayload), description: 'Required only for GRANT, with matching cardId: canonical 34-byte GRANT receipt payload. Example grants one credit from an initial zero ledger; actual counter and balance must match the current ledger.' },
    originId: { ...uuid, description: 'Optional origin audit operation; only used for RECONCILE.' },
  } } satisfies SchemaObject,
  auditStartResponse: { type: 'object', required: ['operationId', 'createdAt'], properties: { operationId, createdAt: dateTime } } satisfies SchemaObject,
  auditOutcomeRequest: { type: 'object', required: ['outcome'], properties: {
    outcome: { type: 'string', enum: ['CLIENT_CONFIRMED', 'UNKNOWN', 'CLIENT_NOT_EXECUTED', 'CLIENT_SUPERSEDED'], example: 'CLIENT_CONFIRMED' },
    cardId: { ...cardId, nullable: true },
  } } satisfies SchemaObject,
  auditEvent: { type: 'object', properties: { outcome: { type: 'string' }, createdAt: dateTime, receipt: { type: 'object', nullable: true, properties: { cardId, counterAfter: { type: 'integer' }, operation: { type: 'string', enum: ['GRANT', 'START', 'END'] } } } } } satisfies SchemaObject,
  auditEntry: { type: 'object', properties: {
    operationId, action: { type: 'string' }, cardId: { ...cardId, nullable: true }, createdAt: dateTime,
    originId: { ...uuid, nullable: true }, staff: { type: 'object', nullable: true, properties: { staffCode: { type: 'string' }, displayName: { type: 'string' } } },
    originStaff: { type: 'object', nullable: true, properties: { staffCode: { type: 'string' }, displayName: { type: 'string' } } },
    outcome: { type: 'string' }, events: { type: 'array', items: { $ref: '#/components/schemas/AuditEvent' } },
  } } satisfies SchemaObject,
  adminSession: { type: 'object', required: ['sessionId', 'nonce', 'expiresAt'], properties: { sessionId, nonce: hex(64, '22'.repeat(32)), expiresAt: dateTime } } satisfies SchemaObject,
  adminActivationRequest: { type: 'object', required: ['cardId', 'profileHash', 'signature'], properties: {
    cardId, profileHash: hex(64, '33'.repeat(32)), signature,
  } } satisfies SchemaObject,
  adminActivated: { type: 'object', required: ['sessionId', 'cardId', 'expiresAt'], properties: { sessionId, cardId, expiresAt: dateTime } } satisfies SchemaObject,
  enrolledCard: { type: 'object', required: ['cardId', 'publicKey'], properties: { cardId, publicKey } } satisfies SchemaObject,
  enrollmentChallengeRequest: { type: 'object', required: ['cardId', 'studentId', 'publicKey'], properties: {
    cardId, studentId: { type: 'string', pattern: '^[A-Za-z0-9]{8,10}$', example: 'CT12345678' },
    classCode: { type: 'string', minLength: 1, maxLength: 64, example: 'CTK45A' },
    publicKey,
  } } satisfies SchemaObject,
  enrollmentChallenge: { type: 'object', required: ['challengeId', 'nonce', 'expiresAt'], properties: { challengeId, nonce: hex(64, '44'.repeat(32)), expiresAt: dateTime } } satisfies SchemaObject,
  enrollmentCompleteRequest: { type: 'object', required: ['challengeId', 'signature'], properties: { challengeId, signature } } satisfies SchemaObject,
  enrollmentResult: { type: 'object', required: ['cardId', 'studentId', 'enrolledAt'], properties: { cardId, studentId: { type: 'string', example: 'CT12345678' }, enrolledAt: dateTime } } satisfies SchemaObject,
  profileRequest: { type: 'object', required: ['cardId', 'studentId', 'displayName', 'classCode', 'expectedVersion'], properties: {
    cardId, studentId: { type: 'string', pattern: '^[A-Za-z0-9]{8,10}$', example: 'CT12345678' }, displayName: { type: 'string', minLength: 1, maxLength: 96, description: 'Trimmed non-empty name, at most 96 UTF-8 bytes, without control characters.', example: 'Nguyen Van A' },
    classCode: { type: 'string', pattern: '^[A-Z0-9]{4,7}$', example: 'CTK45A' }, expectedVersion: hex(24, '55'.repeat(12)),
  } } satisfies SchemaObject,
  profileChallenge: { type: 'object', required: ['operationId', 'nonce', 'expectedVersion', 'expiresAt'], properties: { operationId, nonce: hex(64, '66'.repeat(32)), expectedVersion: hex(24, '55'.repeat(12)), expiresAt: dateTime } } satisfies SchemaObject,
  profilePending: { type: 'object', required: ['state', 'operationId', 'cardId', 'studentId', 'displayName', 'classCode', 'expectedVersion', 'nonce', 'expiresAt'], properties: {
    state: { type: 'string', enum: ['PENDING'] }, operationId, cardId, studentId: { type: 'string' }, displayName: { type: 'string' }, classCode: { type: 'string', nullable: true }, expectedVersion: hex(24, '55'.repeat(12)), nonce: hex(64, '66'.repeat(32)), expiresAt: dateTime,
  } } satisfies SchemaObject,
  profileCompleted: { type: 'object', required: ['state', 'operationId', 'cardId', 'studentId', 'major', 'classCode', 'completedAt'], properties: {
    state: { type: 'string', enum: ['COMPLETED'] }, operationId, cardId, studentId: { type: 'string' }, major: { type: 'string', nullable: true }, classCode: { type: 'string', nullable: true }, completedAt: dateTime,
  } } satisfies SchemaObject,
  profileFound: { oneOf: [{ $ref: '#/components/schemas/ProfilePending' }, { $ref: '#/components/schemas/ProfileCompleted' }], discriminator: { propertyName: 'state' } } satisfies SchemaObject,
  profileReplaceRequest: { type: 'object', required: ['studentId', 'displayName', 'classCode', 'expectedVersion'], properties: {
    studentId: { type: 'string', pattern: '^[A-Za-z0-9]{8,10}$', example: 'CT12345678' }, displayName: { type: 'string', minLength: 1, maxLength: 96, description: 'Trimmed non-empty name, at most 96 UTF-8 bytes, without control characters.', example: 'Nguyen Van A' }, classCode: { type: 'string', pattern: '^[A-Z0-9]{4,7}$', example: 'CTK45A' }, expectedVersion: hex(24, '77'.repeat(12)),
  } } satisfies SchemaObject,
  profileCompleteRequest: { type: 'object', required: ['signature'], properties: { signature } } satisfies SchemaObject,
  profileResult: { type: 'object', required: ['operationId', 'cardId', 'studentId', 'major', 'classCode', 'completedAt', 'alreadyCompleted'], properties: {
    operationId, cardId, studentId: { type: 'string' }, major: { type: 'string', nullable: true }, classCode: { type: 'string', nullable: true }, completedAt: dateTime, alreadyCompleted: { type: 'boolean' },
  } } satisfies SchemaObject,
  receiptVerifyRequest: { type: 'object', required: ['payload', 'signature'], properties: {
    payload: { type: 'string', pattern: '^[0-9a-fA-F]{68}$', example: '01010203040506070800000001030000000011111111111111111111111111111111', description: 'Canonical 34-byte receipt payload in hex. Example has valid field encoding; the real card signature and ledger transition must also verify.' }, signature,
  } } satisfies SchemaObject,
  receiptRecord: { type: 'object', required: ['status', 'cardId', 'counterAfter', 'operation', 'delta', 'balanceAfter', 'visitId', 'recordedAt'], properties: {
    status: { type: 'string', enum: ['recorded', 'duplicate'] }, cardId, counterAfter: { type: 'integer', minimum: 1, maximum: 4294967295 }, operation: { type: 'string', enum: ['GRANT', 'START', 'END'] }, delta: { type: 'integer' }, balanceAfter: { type: 'integer', minimum: 0, maximum: 9999 }, visitId: { type: 'string', nullable: true }, recordedAt: dateTime,
  } } satisfies SchemaObject,
  ledger: { type: 'object', required: ['cardId', 'lastCounter', 'lastBalance', 'activeVisitId'], properties: {
    cardId, lastCounter: { type: 'integer', minimum: 0, maximum: 4294967295 }, lastBalance: { type: 'integer', minimum: 0, maximum: 9999 }, activeVisitId: { type: 'string', nullable: true },
  } } satisfies SchemaObject,
  transactionHistory: { type: 'object', required: ['cardId', 'transactions'], properties: {
    cardId, transactions: { type: 'array', items: { type: 'object', required: ['id', 'counterAfter', 'operation', 'delta', 'balanceAfter', 'verifyStatus', 'recordedAt'], properties: {
      id: uuid, counterAfter: { type: 'integer', minimum: 1, maximum: 4294967295 }, operation: { type: 'string', enum: ['GRANT', 'START', 'END'] }, delta: { type: 'integer' }, balanceAfter: { type: 'integer', minimum: 0, maximum: 9999 }, verifyStatus: { type: 'string', enum: ['verified'] }, recordedAt: dateTime,
    } } },
  } } satisfies SchemaObject,
  storedPayload: { type: 'object', required: ['cardId', 'counterAfter', 'payload'], properties: { cardId, counterAfter: { type: 'integer' }, payload: hex(68, '01010203040506070800000001030000000011111111111111111111111111111111') } } satisfies SchemaObject,
  health: { type: 'object', required: ['status', 'provider', 'database'], properties: { status: { type: 'string', enum: ['ok'] }, provider: { type: 'string', enum: ['postgresql'] }, database: { type: 'string', example: 'labaccess' } } } satisfies SchemaObject,
  greeting: { type: 'string', example: 'Hello World!' } satisfies SchemaObject,
  noContent: { type: 'string', example: '' } satisfies SchemaObject,
};

export const apiComponentSchemas: Record<string, SchemaObject> = {
  ErrorResponse: apiSchemas.error,
  StaffLoginRequest: apiSchemas.staffLoginRequest,
  StaffLoginResponse: apiSchemas.staffLoginResponse,
  Staff: apiSchemas.staff,
  AuditStartRequest: apiSchemas.auditStartRequest,
  AuditStartResponse: apiSchemas.auditStartResponse,
  AuditOutcomeRequest: apiSchemas.auditOutcomeRequest,
  AuditEvent: apiSchemas.auditEvent,
  AuditEntry: apiSchemas.auditEntry,
  AdminSession: apiSchemas.adminSession,
  AdminActivationRequest: apiSchemas.adminActivationRequest,
  AdminActivated: apiSchemas.adminActivated,
  EnrolledCard: apiSchemas.enrolledCard,
  EnrollmentChallengeRequest: apiSchemas.enrollmentChallengeRequest,
  EnrollmentChallenge: apiSchemas.enrollmentChallenge,
  EnrollmentCompleteRequest: apiSchemas.enrollmentCompleteRequest,
  EnrollmentResult: apiSchemas.enrollmentResult,
  ProfileRequest: apiSchemas.profileRequest,
  ProfileChallenge: apiSchemas.profileChallenge,
  ProfilePending: apiSchemas.profilePending,
  ProfileCompleted: apiSchemas.profileCompleted,
  ProfileFound: apiSchemas.profileFound,
  ProfileReplaceRequest: apiSchemas.profileReplaceRequest,
  ProfileCompleteRequest: apiSchemas.profileCompleteRequest,
  ProfileResult: apiSchemas.profileResult,
  ReceiptVerifyRequest: apiSchemas.receiptVerifyRequest,
  ReceiptRecord: apiSchemas.receiptRecord,
  Ledger: apiSchemas.ledger,
  TransactionHistory: apiSchemas.transactionHistory,
  StoredPayload: apiSchemas.storedPayload,
  Health: apiSchemas.health,
  Greeting: apiSchemas.greeting,
};
