import { Body, Controller, Get, Headers, HttpCode, HttpStatus, Param, Post, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiBody, ApiHeader, ApiOperation, ApiParam, ApiResponse, ApiTags } from '@nestjs/swagger';
import { CurrentStaff, StaffAuthGuard } from '../staff-auth/staff-auth.guard.js';
import type { StaffActor } from '../staff-auth/staff-auth.service.js';
import { AdminSessionService } from '../enrollment/admin-session.service.js';
import {
  FoundProfileUpdate,
  ProfileUpdateRequest,
  ProfileUpdateResult,
  ProfileUpdateService,
} from './profile-update.service.js';

@Controller('profile-updates')
@UseGuards(StaffAuthGuard)
@ApiTags('Profile Updates')
@ApiBearerAuth('staff-session')
export class ProfileUpdateController {
  constructor(
    private readonly profileUpdates: ProfileUpdateService,
    private readonly adminSessions: AdminSessionService,
  ) {}

  @Post()
  @ApiOperation({ summary: 'Request a signed profile update', description: 'Creates a one-time card signature challenge for updated studentId, displayName and classCode. Requires the Admin Session activated for the same card.' })
  @ApiHeader({ name: 'x-admin-session', required: true, description: 'Active card-bound Admin Session UUID.', schema: { type: 'string', format: 'uuid', example: '00000000-0000-4000-8000-000000000001' } })
  @ApiBody({ schema: { $ref: '#/components/schemas/ProfileRequest' } })
  @ApiResponse({ status: 201, description: 'Profile update challenge created.', schema: { $ref: '#/components/schemas/ProfileChallenge' } })
  @ApiResponse({ status: 400, description: 'Malformed body, field, card identifier or expected profile version.' })
  @ApiResponse({ status: 401, description: 'Staff or Admin Session is missing, invalid, expired, or inactive.' })
  @ApiResponse({ status: 403, description: 'Admin Session is bound to another card or Staff session.' })
  @ApiResponse({ status: 404, description: 'Card is not enrolled.' })
  @ApiResponse({ status: 409, description: 'Card already has a pending profile update.' })
  async createRequest(
    @Headers('x-admin-session') sessionHeader: string | undefined,
    @Body() body: unknown,
    @CurrentStaff() actor: StaffActor,
  ): Promise<ProfileUpdateRequest> {
    const cardId = this.profileUpdates.requestedCardId(body);
    const adminSessionId = await this.adminSessions.requireCardSession(sessionHeader, cardId, actor.sessionId);
    return this.profileUpdates.createRequest(adminSessionId, body);
  }

  @Get('pending/:cardId')
  @ApiOperation({ summary: 'Read the current profile update state for a card' })
  @ApiHeader({ name: 'x-admin-session', required: true, description: 'Active Admin Session bound to the requested card.', schema: { type: 'string', format: 'uuid', example: '00000000-0000-4000-8000-000000000001' } })
  @ApiParam({ name: 'cardId', description: 'Card identifier: 8 bytes encoded as 16 hexadecimal characters.', schema: { type: 'string', pattern: '^[0-9a-fA-F]{16}$', example: '0102030405060708' } })
  @ApiResponse({ status: 200, description: 'Latest pending or completed profile update.', schema: { $ref: '#/components/schemas/ProfileFound' } })
  @ApiResponse({ status: 400, description: 'Card identifier is malformed.' })
  @ApiResponse({ status: 401, description: 'Staff or Admin Session is missing, invalid, expired, or inactive.' })
  @ApiResponse({ status: 403, description: 'Admin Session is bound to another card or Staff session.' })
  @ApiResponse({ status: 404, description: 'No profile update exists for this card.' })
  async pending(
    @Headers('x-admin-session') sessionHeader: string | undefined,
    @Param('cardId') cardId: string,
    @CurrentStaff() actor: StaffActor,
  ): Promise<FoundProfileUpdate> {
    await this.adminSessions.requireCardSession(sessionHeader, cardId, actor.sessionId);
    return this.profileUpdates.findOpenRequest(cardId);
  }

  @Get(':operationId')
  @ApiOperation({ summary: 'Read a profile update by operation UUID' })
  @ApiHeader({ name: 'x-admin-session', required: true, description: 'Active Admin Session bound to the profile update card.', schema: { type: 'string', format: 'uuid', example: '00000000-0000-4000-8000-000000000001' } })
  @ApiParam({ name: 'operationId', description: 'Profile update operation UUID.', schema: { type: 'string', format: 'uuid', example: '00000000-0000-4000-8000-000000000001' } })
  @ApiResponse({ status: 200, description: 'Pending or completed profile update.', schema: { $ref: '#/components/schemas/ProfileFound' } })
  @ApiResponse({ status: 400, description: 'Operation UUID is malformed.' })
  @ApiResponse({ status: 401, description: 'Staff or Admin Session is missing, invalid, expired, or inactive.' })
  @ApiResponse({ status: 403, description: 'Admin Session is bound to another card or Staff session.' })
  @ApiResponse({ status: 404, description: 'Profile update was not found.' })
  async request(
    @Headers('x-admin-session') sessionHeader: string | undefined,
    @Param('operationId') operationId: string,
    @CurrentStaff() actor: StaffActor,
  ): Promise<FoundProfileUpdate> {
    await this.adminSessions.requireCardSession(sessionHeader, await this.profileUpdates.cardIdOf(operationId), actor.sessionId);
    return this.profileUpdates.findByOperationId(operationId);
  }

  @Post(':operationId/replace')
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Supersede a stale profile update challenge' })
  @ApiHeader({ name: 'x-admin-session', required: true, description: 'Active Admin Session bound to the profile update card.', schema: { type: 'string', format: 'uuid', example: '00000000-0000-4000-8000-000000000001' } })
  @ApiParam({ name: 'operationId', description: 'Stale profile update operation UUID.', schema: { type: 'string', format: 'uuid', example: '00000000-0000-4000-8000-000000000001' } })
  @ApiBody({ schema: { $ref: '#/components/schemas/ProfileReplaceRequest' } })
  @ApiResponse({ status: 200, description: 'New challenge created; previous request superseded.', schema: { $ref: '#/components/schemas/ProfileChallenge' } })
  @ApiResponse({ status: 400, description: 'Malformed UUID, request body or profile values.' })
  @ApiResponse({ status: 401, description: 'Staff or Admin Session is missing, invalid, expired, or inactive.' })
  @ApiResponse({ status: 403, description: 'Admin Session is bound to another card or Staff session.' })
  @ApiResponse({ status: 404, description: 'Profile update was not found.' })
  @ApiResponse({ status: 409, description: 'Update is no longer pending, not stale, or changed concurrently.' })
  async replaceRequest(
    @Headers('x-admin-session') sessionHeader: string | undefined,
    @Param('operationId') operationId: string,
    @Body() body: unknown,
    @CurrentStaff() actor: StaffActor,
  ): Promise<ProfileUpdateRequest> {
    const adminSessionId = await this.adminSessions.requireCardSession(
      sessionHeader,
      await this.profileUpdates.cardIdOf(operationId),
      actor.sessionId,
    );
    return this.profileUpdates.replaceRequest(adminSessionId, operationId, body);
  }

  @Post(':operationId/complete')
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Complete a profile update using the card signature' })
  @ApiHeader({ name: 'x-admin-session', required: true, description: 'Active Admin Session bound to the profile update card.', schema: { type: 'string', format: 'uuid', example: '00000000-0000-4000-8000-000000000001' } })
  @ApiParam({ name: 'operationId', description: 'Profile update operation UUID.', schema: { type: 'string', format: 'uuid', example: '00000000-0000-4000-8000-000000000001' } })
  @ApiBody({ schema: { $ref: '#/components/schemas/ProfileCompleteRequest' } })
  @ApiResponse({ status: 200, description: 'Profile update completed, or previously completed result returned.', schema: { $ref: '#/components/schemas/ProfileResult' } })
  @ApiResponse({ status: 400, description: 'Malformed UUID or signature encoding.' })
  @ApiResponse({ status: 401, description: 'Staff or Admin Session is missing, invalid, expired, or inactive.' })
  @ApiResponse({ status: 403, description: 'Admin Session is bound to another card or Staff session.' })
  @ApiResponse({ status: 404, description: 'Profile update was not found.' })
  @ApiResponse({ status: 409, description: 'Challenge expired, superseded, stale, or no longer current.' })
  @ApiResponse({ status: 422, description: 'Card signature does not verify or card is not enrolled.' })
  async completeRequest(
    @Headers('x-admin-session') sessionHeader: string | undefined,
    @Param('operationId') operationId: string,
    @Body() body: unknown,
    @CurrentStaff() actor: StaffActor,
  ): Promise<ProfileUpdateResult> {
    await this.adminSessions.requireCardSession(sessionHeader, await this.profileUpdates.cardIdOf(operationId), actor.sessionId);
    return this.profileUpdates.completeRequest(operationId, body);
  }
}
