import {
  AuthorizationSummaryInteraction,
  AuthorizationSummaryResponseBody,
  AuthorizationSummaryResult,
} from '@/types/authorization-summary';

const API_BASE_URL = '/api';

class AuthorizationSummaryService {
  private getAuthHeaders(): Record<string, string> {
    const token = typeof window !== 'undefined' ? localStorage.getItem('access_token') : null;
    return {
      'Content-Type': 'application/json',
      ...(token && { Authorization: `Bearer ${token}` }),
    };
  }

  /**
   * Envia uma interação da consulta. Devolve o corpo e o status recebidos e não lança erro
   * em 401, 403, 404, 422 e 503: a tela decide o que mostrar a partir deles.
   * Só uma falha de rede lança erro.
   */
  async interact(
    interaction: AuthorizationSummaryInteraction
  ): Promise<AuthorizationSummaryResult> {
    try {
      const response = await fetch(`${API_BASE_URL}/authorization-summary/interactions`, {
        method: 'POST',
        headers: this.getAuthHeaders(),
        body: JSON.stringify(interaction),
      });
      const data: AuthorizationSummaryResponseBody = await response.json().catch(() => ({}));
      return { data, status: response.status };
    } catch (error) {
      console.error('Error interacting with authorization summary:', error);
      throw error;
    }
  }
}

export const authorizationSummaryService = new AuthorizationSummaryService();
export default AuthorizationSummaryService;
