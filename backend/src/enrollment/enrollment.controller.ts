import { Body, Controller, Get, Headers, Param, Post, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiBody, ApiHeader, ApiOperation, ApiParam, ApiResponse, ApiTags } from '@nestjs/swagger';
import { CurrentStaff, StaffAuthGuard } from '../staff-auth/staff-auth.guard.js';
import type { StaffActor } from '../staff-auth/staff-auth.service.js';
import { AdminSessionService } from './admin-session.service.js';
import { type EnrolledCard, EnrollmentChallengeResponse, EnrollmentResult, EnrollmentService } from './enrollment.service.js';

@Controller('enrollments')
@ApiTags('Enrollment')
export class EnrollmentController {
  constructor(
    private readonly enrollment: EnrollmentService,
    private readonly adminSessions: AdminSessionService,
  ) {}

  @Get('cards/:cardId')
  @ApiOperation({ summary: 'Read a card public key from enrollment records' })
  @ApiParam({ name: 'cardId', description: 'Card identifier: 8 bytes encoded as 16 hexadecimal characters.', schema: { type: 'string', pattern: '^[0-9a-fA-F]{16}$', example: '0102030405060708' } })
  @ApiResponse({ status: 200, description: 'Enrolled card public key.', schema: { $ref: '#/components/schemas/EnrolledCard' } })
  @ApiResponse({ status: 400, description: 'Card identifier is not 16 hexadecimal characters.' })
  @ApiResponse({ status: 404, description: 'Card is not enrolled.' })
  @ApiResponse({ status: 422, description: 'Stored public key is not a valid P-256 point.' })
  enrolledCard(@Param('cardId') cardId: string): Promise<EnrolledCard> {
    return this.enrollment.readEnrolledCard(cardId);
  }

  @Post('challenges')
  @UseGuards(StaffAuthGuard)
  @ApiBearerAuth('staff-session')
  @ApiOperation({ summary: 'Create a card enrollment challenge', description: 'Requires a Staff Bearer session and an active x-admin-session. Provide the card identifier, student identifier, optional class code and valid uncompressed P-256 public key. The card must sign the returned nonce to complete enrollment.' })
  @ApiHeader({ name: 'x-admin-session', required: true, description: 'UUID from POST /admin/sessions; must be active and belong to the current Staff session.', schema: { type: 'string', format: 'uuid', example: '00000000-0000-4000-8000-000000000001' } })
  @ApiBody({ schema: { $ref: '#/components/schemas/EnrollmentChallengeRequest' } })
  @ApiResponse({ status: 201, description: 'One-time enrollment challenge created (5-minute expiry).', schema: { $ref: '#/components/schemas/EnrollmentChallenge' } })
  @ApiResponse({ status: 400, description: 'Invalid body fields, card identifier, student identifier, class code, or P-256 public key.' })
  @ApiResponse({ status: 401, description: 'Staff or Admin Session is missing, invalid, expired, or inactive.' })
  @ApiResponse({ status: 403, description: 'Admin Session belongs to another Staff session.' })
  @ApiResponse({ status: 409, description: 'Card is already enrolled.' })
  async createChallenge(
    @Headers('x-admin-session') sessionHeader: string | undefined,
    @Body() body: unknown,
    @CurrentStaff() actor: StaffActor,
  ): Promise<EnrollmentChallengeResponse> {
    const adminSessionId = await this.adminSessions.requireActiveSession(sessionHeader, actor.sessionId);
    return this.enrollment.createChallenge(adminSessionId, body);
  }

  @Post('complete')
  @UseGuards(StaffAuthGuard)
  @ApiBearerAuth('staff-session')
  @ApiOperation({ summary: 'Complete card enrollment using the card signature' })
  @ApiHeader({ name: 'x-admin-session', required: true, description: 'The active Admin Session that owns the enrollment challenge.', schema: { type: 'string', format: 'uuid', example: '00000000-0000-4000-8000-000000000001' } })
  @ApiBody({ schema: { $ref: '#/components/schemas/EnrollmentCompleteRequest' } })
  @ApiResponse({ status: 201, description: 'Card enrolled and initial ledger created.', schema: { $ref: '#/components/schemas/EnrollmentResult' } })
  @ApiResponse({ status: 400, description: 'Malformed challenge UUID or signature encoding.' })
  @ApiResponse({ status: 401, description: 'Staff or Admin Session is missing, invalid, expired, or inactive; or challenge belongs to another Admin Session.' })
  @ApiResponse({ status: 403, description: 'Admin Session belongs to another Staff session.' })
  @ApiResponse({ status: 404, description: 'Challenge was not found.' })
  @ApiResponse({ status: 409, description: 'Challenge is expired, already used, or card has already been enrolled.' })
  @ApiResponse({ status: 422, description: 'Card signature does not verify.' })
  async completeEnrollment(
    @Headers('x-admin-session') sessionHeader: string | undefined,
    @Body() body: unknown,
    @CurrentStaff() actor: StaffActor,
  ): Promise<EnrollmentResult> {
    const adminSessionId = await this.adminSessions.requireActiveSession(sessionHeader, actor.sessionId);
    return this.enrollment.completeEnrollment(adminSessionId, body);
  }
}
