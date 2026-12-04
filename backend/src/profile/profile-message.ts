import { majorFromStudentId } from '../enrollment/enrollment-input.js';
import { CARD_ID_BYTES, NONCE_BYTES, PUBLIC_KEY_HASH_BYTES } from '../enrollment/enrollment-message.js';

export const PROFILE_DOMAIN = 'LABACCESS-PROFILE-v1';
export const PROFILE_HASH_BYTES = 32;
export const PROFILE_MESSAGE_BYTES = 124;
export const EXPECTED_VERSION_BYTES = 12;
export const PROFILE_SCHEMA_VERSION = 0x02;

const DOMAIN_BYTES = Buffer.from(PROFILE_DOMAIN, 'ascii');
const LENGTH_FIELD_MAX = 0xff;
const INVALID_ASCII_IDENTIFIER_CHARACTER = /[^A-Z0-9]/;

export interface ProfileMessageFields {
  cardId: Buffer;
  publicKeyHash: Buffer;
  nonce: Buffer;
  profileHash: Buffer;
}

export interface ProfilePlaintextFields {
  studentId: string;
  displayName: string;
  classCode: string;
}

function requireLength(value: Buffer, expectedBytes: number, field: string): void {
  if (value.length !== expectedBytes) {
    throw new RangeError(`${field} must be ${expectedBytes} bytes, received ${value.length}`);
  }
}

function requireLengthField(value: Buffer, field: string): number {
  if (value.length < 1 || value.length > LENGTH_FIELD_MAX) {
    throw new RangeError(`${field} must be 1..${LENGTH_FIELD_MAX} bytes, received ${value.length}`);
  }
  return value.length;
}

export function buildProfileMessage({ cardId, publicKeyHash, nonce, profileHash }: ProfileMessageFields): Buffer {
  requireLength(cardId, CARD_ID_BYTES, 'cardId');
  requireLength(publicKeyHash, PUBLIC_KEY_HASH_BYTES, 'publicKeyHash');
  requireLength(nonce, NONCE_BYTES, 'nonce');
  requireLength(profileHash, PROFILE_HASH_BYTES, 'profileHash');

  return Buffer.concat([DOMAIN_BYTES, cardId, publicKeyHash, nonce, profileHash]);
}

export function buildProfilePlaintext({ studentId, displayName, classCode }: ProfilePlaintextFields): Buffer {
  const normalizedStudentId = studentId.toUpperCase();
  if (INVALID_ASCII_IDENTIFIER_CHARACTER.test(normalizedStudentId)) {
    throw new RangeError('studentId must contain ASCII letters and digits');
  }
  const studentIdBytes = Buffer.from(normalizedStudentId, 'ascii');
  const studentIdLength = requireLengthField(studentIdBytes, 'studentId');
  const nameBytes = Buffer.from(displayName, 'utf8');
  const nameLength = requireLengthField(nameBytes, 'displayName');

  if (classCode.length < 4 || classCode.length > 7 || INVALID_ASCII_IDENTIFIER_CHARACTER.test(classCode)) {
    throw new RangeError('classCode must be 4..7 uppercase ASCII letters and digits');
  }
  const classBytes = Buffer.from(classCode, 'ascii');
  const majorBytes = Buffer.from(majorFromStudentId(studentId) ?? '', 'utf8');
  return Buffer.concat([
    Buffer.from([PROFILE_SCHEMA_VERSION, studentIdLength]),
    studentIdBytes,
    Buffer.from([nameLength]),
    nameBytes,
    Buffer.from([classBytes.length]),
    classBytes,
    Buffer.from([majorBytes.length]),
    majorBytes,
  ]);
}
