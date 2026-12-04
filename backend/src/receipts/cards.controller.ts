import { Controller, Get, HttpCode, Param } from '@nestjs/common';
import { ApiOperation, ApiParam, ApiResponse, ApiTags } from '@nestjs/swagger';
import { ReceiptsService, type StoredReceiptPayload, type TransactionHistory } from './receipts.service.js';

@Controller('cards')
@ApiTags('Cards & Transactions')
export class CardsController {
  constructor(private readonly receipts: ReceiptsService) {}

  @Get(':cardId/transactions')
  @HttpCode(200)
  @ApiOperation({ summary: 'List verified transactions for an enrolled card', description: 'Returns all transactions in ascending counter order.' })
  @ApiParam({ name: 'cardId', description: 'Card identifier: 8 bytes encoded as 16 hexadecimal characters.', schema: { type: 'string', pattern: '^[0-9a-fA-F]{16}$', example: '0102030405060708' } })
  @ApiResponse({ status: 200, description: 'Transaction history.', schema: { $ref: '#/components/schemas/TransactionHistory' } })
  @ApiResponse({ status: 400, description: 'Card identifier is malformed.' })
  @ApiResponse({ status: 404, description: 'Card is not enrolled.' })
  @ApiResponse({ status: 409, description: 'Stored transaction values are outside contract bounds.' })
  transactions(@Param('cardId') cardId: string): Promise<TransactionHistory> {
    return this.receipts.listTransactions(cardId);
  }

  @Get(':cardId/transactions/:counterAfter')
  @HttpCode(200)
  @ApiOperation({ summary: 'Read the stored canonical receipt payload for a transaction' })
  @ApiParam({ name: 'cardId', description: 'Card identifier: 8 bytes encoded as 16 hexadecimal characters.', schema: { type: 'string', pattern: '^[0-9a-fA-F]{16}$', example: '0102030405060708' } })
  @ApiParam({ name: 'counterAfter', description: 'Receipt counter in the range 1..4294967295.', schema: { type: 'integer', minimum: 1, maximum: 4294967295, example: 1 } })
  @ApiResponse({ status: 200, description: 'Stored 34-byte canonical payload.', schema: { $ref: '#/components/schemas/StoredPayload' } })
  @ApiResponse({ status: 400, description: 'Card identifier or transaction counter is invalid.' })
  @ApiResponse({ status: 404, description: 'No receipt is stored for this card and counter.' })
  @ApiResponse({ status: 409, description: 'Stored payload does not match the requested transaction identity.' })
  storedPayload(
    @Param('cardId') cardId: string,
    @Param('counterAfter') counterAfter: string,
  ): Promise<StoredReceiptPayload> {
    return this.receipts.readStoredPayload(cardId, counterAfter);
  }
}
