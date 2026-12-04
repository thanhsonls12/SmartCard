import { NestFactory } from '@nestjs/core';
import { DocumentBuilder, SwaggerModule } from '@nestjs/swagger';
import { AppModule } from './app.module.js';
import { apiComponentSchemas } from './openapi/api-docs.js';

async function bootstrap() {
  const app = await NestFactory.create(AppModule);
  const openApiConfig = new DocumentBuilder()
    .setTitle('LabAccess API')
    .setDescription(
      'Local development and demonstration API. Staff authentication uses opaque, revocable Bearer session tokens (not JWT). Card-administration endpoints additionally require the x-admin-session header where documented. API and interactive documentation are bound to localhost only.',
    )
    .setVersion('1.0.0')
    .addBearerAuth(
      {
        type: 'http',
        scheme: 'bearer',
        bearerFormat: 'Opaque Staff session token (not JWT)',
        description: 'Obtain an opaque token from POST /staff/auth/login. The server checks its hash and active session on every request.',
      },
      'staff-session',
    )
    .addTag('Staff Authentication', 'Staff login, current session and logout')
    .addTag('Staff Audit', 'Staff operation audit trail')
    .addTag('Admin Sessions', 'Short-lived card-bound administration sessions')
    .addTag('Enrollment', 'Card enrollment challenges and enrolled-card lookup')
    .addTag('Profile Updates', 'Signed student profile changes')
    .addTag('Receipts', 'Receipt verification and card ledger')
    .addTag('Cards & Transactions', 'Card transaction history and stored canonical receipt payloads')
    .addTag('Health Check', 'Backend and database health')
    .build();
  const document = SwaggerModule.createDocument(app, openApiConfig);
  document.components ??= {};
  document.components.schemas = {
    ...document.components.schemas,
    ...apiComponentSchemas,
  };
  for (const path of Object.values(document.paths)) {
    for (const method of ['get', 'post', 'put', 'patch', 'delete', 'head', 'options'] as const) {
      const operation = path?.[method];
      for (const [status, response] of Object.entries(operation?.responses ?? {})) {
        if (response && Number(status) >= 400 && !('$ref' in response) && !response.content) {
          response.content = { 'application/json': { schema: { $ref: '#/components/schemas/ErrorResponse' } } };
        }
      }
    }
  }
  SwaggerModule.setup('docs', app, document, {
    swaggerOptions: {
      docExpansion: 'list',
      operationsSorter: 'alpha',
      persistAuthorization: false,
      validatorUrl: null,
      displayRequestDuration: true,
    },
  });
  await app.listen(Number(process.env.PORT ?? 3100), '127.0.0.1');
}

await bootstrap();
