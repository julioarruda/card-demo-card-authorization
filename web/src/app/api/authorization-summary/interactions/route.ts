import { NextRequest, NextResponse } from 'next/server';
import { forwardAuthRequest, handleAuthApiResponse } from '@/lib/auth-middleware';

// POST /api/authorization-summary/interactions - Interação da consulta de conta e resumo de autorizações (API-1).
// Devolve o corpo e o status recebidos do api, inclusive 401, 403, 404, 422 e 503.
export async function POST(request: NextRequest) {
  try {
    const body = await request.json();
    const response = await forwardAuthRequest(
      '/api/account-authorization-summary/interactions',
      'POST',
      request,
      body
    );
    const result = await handleAuthApiResponse(response);
    return NextResponse.json(result.data, { status: result.status });
  } catch (error) {
    console.error('Error interacting with authorization summary:', error);
    return NextResponse.json(
      { error: 'Failed to interact with authorization summary' },
      { status: 500 }
    );
  }
}
