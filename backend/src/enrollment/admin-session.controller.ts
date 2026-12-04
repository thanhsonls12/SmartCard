import { Body, Controller, HttpCode, HttpStatus, Param, Post, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiBody, ApiOperation, ApiParam, ApiResponse, ApiTags } from '@nestjs/swagger';
import { CurrentStaff, StaffAuthGuard } from '../staff-auth/staff-auth.guard.js';
import type { StaffActor } from '../staff-auth/staff-auth.service.js';
import {
  ActivatedAdminSession,
  AdminSessionService,
  IssuedAdminSession,
} from './admin-session.service.js';

@Controller('admin')
@UseGuards(StaffAuthGuard)
@ApiTags('Admin Sessions')
@ApiBearerAuth('staff-session')
export class AdminSessionController {
  constructor(private readonly adminSessions: AdminSessionService) {}

  @Post('sessions')
  @ApiOperation({ summary: 'Issue a short-lived card administration session', description: 'Creates a 30-minute session bound to the current Staff session. Activate it with a card signature before use in card operations.' })
  @ApiResponse({ status: 201, description: 'Admin session issued.', schema: { $ref: '#/components/schemas/AdminSession' } })
  @ApiResponse({ status: 401, description: 'Staff session is missing or inactive.' })
  issueSession(@CurrentStaff() actor: StaffActor): Promise<IssuedAdminSession> {
    return this.adminSessions.issueSession(actor.sessionId);
  }

  @Post('sessions/:sessionId/activate')
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Activate an Admin Session with a card signature', description: 'The card signs the session nonce and current profile hash using its enrolled P-256 private key.' })
  @ApiParam({ name: 'sessionId', description: 'Admin session UUID returned by POST /admin/sessions.', schema: { type: 'string', format: 'uuid', example: '00000000-0000-4000-8000-000000000001' } })
  @ApiBody({ schema: { $ref: '#/components/schemas/AdminActivationRequest' } })
  @ApiResponse({ status: 200, description: 'Session activated and bound to the specified card.', schema: { $ref: '#/components/schemas/AdminActivated' } })
  @ApiResponse({ status: 400, description: 'Malformed signature, card identifier, or profile hash.' })
  @ApiResponse({ status: 401, description: 'Staff or Admin Session is missing, inactive, or expired; sessionId is malformed.' })
  @ApiResponse({ status: 403, description: 'Admin Session belongs to another Staff session.' })
  @ApiResponse({ status: 404, description: 'Card is not enrolled.' })
  @ApiResponse({ status: 409, description: 'Admin session has already been activated.' })
  @ApiResponse({ status: 422, description: 'Enrolled public key or card signature is invalid.' })
  activateSession(
    @Param('sessionId') sessionId: string,
    @Body() body: unknown,
    @CurrentStaff() actor: StaffActor,
  ): Promise<ActivatedAdminSession> {
    return this.adminSessions.activateSession(sessionId, body, actor.sessionId);
  }
}
