import { Body, Controller, Get, HttpCode, Param, Post, Query, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiBody, ApiOperation, ApiParam, ApiQuery, ApiResponse, ApiTags } from '@nestjs/swagger';
import { CurrentStaff, StaffAuthGuard } from '../staff-auth.guard.js';
import type { StaffActor } from '../staff-auth.service.js';
import { StaffAuditService } from './staff-audit.service.js';

@Controller('staff/audit')
@UseGuards(StaffAuthGuard)
@ApiTags('Staff Audit')
@ApiBearerAuth('staff-session')
export class StaffAuditController {
  constructor(private readonly audit: StaffAuditService) {}

  @Post()
  @ApiOperation({ summary: 'Begin a Staff audit operation', description: 'Records the start of a Staff operation. GRANT requires expectedPayload; originId is accepted only for RECONCILE.' })
  @ApiBody({ schema: { $ref: '#/components/schemas/AuditStartRequest' } })
  @ApiResponse({ status: 201, description: 'Audit operation created.', schema: { $ref: '#/components/schemas/AuditStartResponse' } })
  @ApiResponse({ status: 400, description: 'Invalid action, card identifier, grant payload, or reconciliation origin.' })
  @ApiResponse({ status: 401, description: 'Staff session is missing or inactive.' })
  @ApiResponse({ status: 409, description: 'Grant intent does not match the current ledger or audit origin.' })
  begin(@CurrentStaff() actor: StaffActor, @Body() body: unknown) {
    return this.audit.begin(actor, body);
  }

  @Post(':id/outcome')
  @HttpCode(204)
  @ApiOperation({ summary: 'Record a client-side audit outcome' })
  @ApiParam({ name: 'id', description: 'Audit operation UUID', schema: { type: 'string', format: 'uuid', example: '00000000-0000-4000-8000-000000000001' } })
  @ApiBody({ schema: { $ref: '#/components/schemas/AuditOutcomeRequest' } })
  @ApiResponse({ status: 204, description: 'Outcome recorded; no response body.' })
  @ApiResponse({ status: 400, description: 'Invalid operation identifier, outcome, or action/outcome combination.' })
  @ApiResponse({ status: 401, description: 'Staff session is missing or inactive.' })
  @ApiResponse({ status: 403, description: 'Operation belongs to a different Staff session.' })
  @ApiResponse({ status: 404, description: 'Audit operation was not found.' })
  @ApiResponse({ status: 409, description: 'Outcome card identifier differs from the operation.' })
  async outcome(@CurrentStaff() actor: StaffActor, @Param('id') id: string, @Body() body: unknown) {
    await this.audit.outcome(actor, id, body);
  }

  @Get()
  @ApiOperation({ summary: 'List Staff audit operations', description: 'Optional filters are combined. Results are newest first and limited to 100 operations.' })
  @ApiQuery({ name: 'cardId', required: false, description: 'Exactly 8 bytes encoded as 16 hexadecimal characters.', schema: { type: 'string', pattern: '^[0-9a-fA-F]{16}$', example: '0102030405060708' } })
  @ApiQuery({ name: 'staffCode', required: false, schema: { type: 'string', pattern: '^[A-Z0-9_-]{1,20}$', example: 'STF001' } })
  @ApiQuery({ name: 'from', required: false, description: 'Inclusive UTC timestamp.', schema: { type: 'string', format: 'date-time', example: '2026-12-01T00:00:00.000Z' } })
  @ApiQuery({ name: 'to', required: false, description: 'Exclusive UTC timestamp; must be later than from.', schema: { type: 'string', format: 'date-time', example: '2026-12-04T00:00:00.000Z' } })
  @ApiResponse({ status: 200, description: 'Matching audit operations.', schema: { type: 'array', items: { $ref: '#/components/schemas/AuditEntry' } } })
  @ApiResponse({ status: 400, description: 'Invalid filter or date range.' })
  @ApiResponse({ status: 401, description: 'Staff session is missing or inactive.' })
  list(@Query('cardId') cardId: unknown, @Query('staffCode') staffCode: unknown,
      @Query('from') from: unknown, @Query('to') to: unknown) {
    return this.audit.list(cardId, staffCode, from, to);
  }
}
