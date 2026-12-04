import { BadRequestException, Body, Controller, Get, HttpCode, Param, Post, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiBody, ApiOperation, ApiParam, ApiResponse, ApiTags } from '@nestjs/swagger';
import { isUuid } from '../enrollment/enrollment-input.js';
import { CurrentStaff, StaffAuthGuard } from '../staff-auth/staff-auth.guard.js';
import type { StaffActor } from '../staff-auth/staff-auth.service.js';
import { ReceiptsService, type LedgerSnapshot, type ReceiptRecord } from './receipts.service.js';

@Controller('receipts')
@ApiTags('Receipts')
export class ReceiptsController {
  constructor(private readonly receipts: ReceiptsService) {}

  @Post('verify')
  @HttpCode(201)
  @ApiOperation({ summary: 'Verify and record a card receipt', description: 'Verifies the canonical receipt bytes and ECDSA signature against the enrolled card public key, then atomically advances the ledger. GRANT receipts must use the Staff audit endpoint.' })
  @ApiBody({ schema: { $ref: '#/components/schemas/ReceiptVerifyRequest' } })
  @ApiResponse({ status: 201, description: 'Receipt recorded or idempotent duplicate returned.', schema: { $ref: '#/components/schemas/ReceiptRecord' } })
  @ApiResponse({ status: 400, description: 'Malformed payload or signature encoding.' })
  @ApiResponse({ status: 401, description: 'A public receipt-verification request cannot record a GRANT operation.' })
  @ApiResponse({ status: 409, description: 'Ledger transition, counter, or duplicate receipt conflicts with current state.' })
  @ApiResponse({ status: 422, description: 'Card is not enrolled or receipt signature does not verify.' })
  verify(@Body() body: unknown): Promise<ReceiptRecord> {
    return this.receipts.verifyReceipt(body, undefined, true);
  }

  @Post('staff/:operationId/verify')
  @HttpCode(201)
  @UseGuards(StaffAuthGuard)
  @ApiBearerAuth('staff-session')
  @ApiOperation({ summary: 'Verify a receipt for an audited Staff operation', description: 'Requires a Staff session and links the verified signed receipt to the specified audit operation. Used for grant and reconciliation flows.' })
  @ApiParam({ name: 'operationId', description: 'Staff audit operation UUID.', schema: { type: 'string', format: 'uuid', example: '00000000-0000-4000-8000-000000000001' } })
  @ApiBody({ schema: { $ref: '#/components/schemas/ReceiptVerifyRequest' } })
  @ApiResponse({ status: 201, description: 'Receipt verified and linked to the audit operation.', schema: { $ref: '#/components/schemas/ReceiptRecord' } })
  @ApiResponse({ status: 400, description: 'Invalid operation UUID, payload or signature encoding.' })
  @ApiResponse({ status: 401, description: 'Staff session is missing or inactive.' })
  @ApiResponse({ status: 403, description: 'Audit operation belongs to another Staff session.' })
  @ApiResponse({ status: 404, description: 'Audit operation was not found.' })
  @ApiResponse({ status: 409, description: 'Audit operation or ledger state conflicts with receipt.' })
  @ApiResponse({ status: 422, description: 'Card is not enrolled or receipt signature does not verify.' })
  verifyStaff(@CurrentStaff() actor: StaffActor, @Param('operationId') operationId: string,
      @Body() body: unknown): Promise<ReceiptRecord> {
    if (!isUuid(operationId)) { throw new BadRequestException('invalid operationId'); }
    return this.receipts.verifyReceipt(body, { actor, operationId });
  }

  @Get('ledger/:cardId')
  @HttpCode(200)
  @ApiOperation({ summary: 'Read the reconciled ledger snapshot for a card' })
  @ApiParam({ name: 'cardId', description: 'Card identifier: 8 bytes encoded as 16 hexadecimal characters.', schema: { type: 'string', pattern: '^[0-9a-fA-F]{16}$', example: '0102030405060708' } })
  @ApiResponse({ status: 200, description: 'Latest verified ledger snapshot.', schema: { $ref: '#/components/schemas/Ledger' } })
  @ApiResponse({ status: 400, description: 'Card identifier is malformed.' })
  @ApiResponse({ status: 404, description: 'Card has no ledger row.' })
  @ApiResponse({ status: 409, description: 'Stored ledger values are outside contract bounds.' })
  ledger(@Param('cardId') cardId: string): Promise<LedgerSnapshot> {
    return this.receipts.readLedger(cardId);
  }
}
