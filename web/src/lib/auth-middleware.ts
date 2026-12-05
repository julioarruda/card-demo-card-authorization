import { NextRequest } from 'next/server';

// Endereço do api; só o servidor Next.js o conhece.
const BACKEND_API_URL = process.env.BACKEND_API_URL || 'http://localhost:8080';

/**
 * Repassa o pedido ao api com o mesmo cabeçalho Authorization recebido.
 * Não interpreta o token: 401 e 403 são decisão do api.
 */
export async function forwardAuthRequest(
  path: string,
  method: string,
  request: NextRequest,
  body?: unknown
): Promise<Response> {
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
  };
  const authorization = request.headers.get('authorization');
  if (authorization) {
    headers['Authorization'] = authorization;
  }

  const init: RequestInit = { method, headers, cache: 'no-store' };
  if (body !== undefined) {
    init.body = JSON.stringify(body);
  }

  return fetch(`${BACKEND_API_URL}${path}`, init);
}

/**
 * Devolve o corpo e o status recebidos do api, sem alterá-los.
 * Um corpo vazio ou que não é JSON vira um objeto vazio.
 */
export async function handleAuthApiResponse(
  response: Response
): Promise<{ data: unknown; status: number }> {
  const text = await response.text();
  let data: unknown = {};
  if (text) {
    try {
      data = JSON.parse(text);
    } catch {
      data = {};
    }
  }
  return { data, status: response.status };
}
