import { Body, Controller, Get, Header, HttpCode, Post, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiBody, ApiOperation, ApiResponse, ApiTags } from '@nestjs/swagger';
import { CurrentStaff, StaffAuthGuard } from './staff-auth.guard.js';
import { StaffAuthService, type StaffActor } from './staff-auth.service.js';

@Controller('staff/auth')
@ApiTags('Staff Authentication')
export class StaffAuthController {
  constructor(private readonly auth: StaffAuthService) {}

  @Post('login')
  @HttpCode(200)
  @Header('Cache-Control', 'no-store')
  @ApiOperation({ summary: 'Create an opaque Staff session', description: 'Verifies the Staff username and password, then issues a random 256-bit opaque session token. The token is revocable and expires after eight hours; it is not a JWT.' })
  @ApiBody({ schema: { $ref: '#/components/schemas/StaffLoginRequest' } })
  @ApiResponse({ status: 200, description: 'Staff session created.', schema: { $ref: '#/components/schemas/StaffLoginResponse' } })
  @ApiResponse({ status: 400, description: 'Malformed request body.' })
  @ApiResponse({ status: 401, description: 'Credentials are invalid or Staff account is inactive.' })
  @ApiResponse({ status: 429, description: 'Too many login attempts.' })
  login(@Body() body: unknown) {
    return this.auth.login(body);
  }

  @Get('me')
  @UseGuards(StaffAuthGuard)
  @Header('Cache-Control', 'no-store')
  @ApiBearerAuth('staff-session')
  @ApiOperation({ summary: 'Get the authenticated Staff identity' })
  @ApiResponse({ status: 200, description: 'Current active Staff session.', schema: { $ref: '#/components/schemas/Staff' } })
  @ApiResponse({ status: 401, description: 'Bearer token is missing, invalid, revoked, or expired.' })
  me(@CurrentStaff() actor: StaffActor) {
    return { staffCode: actor.staffCode, username: actor.username, displayName: actor.displayName, expiresAt: actor.expiresAt };
  }

  @Post('logout')
  @HttpCode(204)
  @UseGuards(StaffAuthGuard)
  @ApiBearerAuth('staff-session')
  @ApiOperation({ summary: 'Revoke the current Staff session' })
  @ApiResponse({ status: 204, description: 'Session revoked; no response body.' })
  @ApiResponse({ status: 401, description: 'Bearer token is missing, invalid, revoked, or expired.' })
  async logout(@CurrentStaff() actor: StaffActor): Promise<void> {
    await this.auth.logout(actor);
  }
}
