import {
  AuthorizationDetailAction,
  AuthorizationDetailInteraction,
  AuthorizationDetailResult,
  AuthorizationDetailScreen,
} from '@/types/authorization-detail';

const API_BASE_URL = '/api';

class AuthorizationDetailService {
  private getAuthHeaders(): Record<string, string> {
    const token = typeof window !== 'undefined' ? localStorage.getItem('access_token') : null;
    return {
      'Content-Type': 'application/json',
      ...(token && { Authorization: `Bearer ${token}` }),
    };
  }

  /**
   * Envia uma interação do detalhe. Devolve o corpo e o status recebidos e não lança erro
   * em 401, 403, 404, 422 e 503: a tela decide o que mostrar a partir deles.
   * Só uma falha de rede lança erro. Conta e chave ausentes não vão no corpo (nenhuma seleção).
   */
  async interact(
    action: AuthorizationDetailAction,
    accountId?: string,
    authorizationKey?: string
  ): Promise<AuthorizationDetailResult> {
    const interaction: AuthorizationDetailInteraction = {
      action,
      ...(accountId !== undefined && { account_id: accountId }),
      ...(authorizationKey !== undefined && { authorization_key: authorizationKey }),
    };
    try {
      const response = await fetch(`${API_BASE_URL}/authorization-detail/interactions`, {
        method: 'POST',
        headers: this.getAuthHeaders(),
        body: JSON.stringify(interaction),
      });
      const data: AuthorizationDetailScreen = await response.json().catch(() => ({}));
      return { data, status: response.status };
    } catch (error) {
      console.error('Error interacting with authorization detail:', error);
      throw error;
    }
  }
}

export const authorizationDetailService = new AuthorizationDetailService();
export default AuthorizationDetailService;
