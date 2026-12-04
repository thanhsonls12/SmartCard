import { Controller, Get } from '@nestjs/common';
import { ApiOperation, ApiResponse, ApiTags } from '@nestjs/swagger';
import { DatabaseService, DatabaseStatus } from './database.service.js';

@Controller('health')
@ApiTags('Health Check')
export class DatabaseController {
  constructor(private readonly database: DatabaseService) {}

  @Get('database')
  @ApiOperation({ summary: 'Check PostgreSQL connectivity and current database', description: 'Executes a query through the configured Prisma connection and returns the connected database name.' })
  @ApiResponse({ status: 200, description: 'Database connection is healthy.', schema: { type: 'object', required: ['status', 'provider', 'database'], properties: { status: { type: 'string', example: 'ok' }, provider: { type: 'string', example: 'postgresql' }, database: { type: 'string', example: 'labaccess' } } } })
  @ApiResponse({ status: 500, description: 'Database is unavailable or the query failed.' })
  checkDatabase(): Promise<DatabaseStatus> {
    return this.database.checkConnection();
  }
}
