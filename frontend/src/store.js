import { create } from 'zustand'
import { Client } from '@stomp/stompjs'
import { API_BASE, apiRequest } from './api'

const processedEvents = new Set()

export const useAuthStore = create((set) => ({
  token: localStorage.getItem('syncboard-token'),
  user: JSON.parse(localStorage.getItem('syncboard-user') || 'null'),
  setAuth: (auth) => {
    localStorage.setItem('syncboard-token', auth.accessToken)
    localStorage.setItem('syncboard-user', JSON.stringify(auth.user))
    set({ token: auth.accessToken, user: auth.user })
  },
  logout: () => {
    localStorage.removeItem('syncboard-token')
    localStorage.removeItem('syncboard-user')
    set({ token: null, user: null })
  },
}))

export const useKanbanStore = create((set, get) => ({
  board: null,
  columns: [],
  error: '',
  loading: false,
  wsConnected: false,
  wsError: '',
  stompClient: null,
  subscribedBoardId: null,
  lastEventSequence: 0,
  conflictFeedback: '',
  presence: [],
  presenceSessionId: crypto.randomUUID(),
  presenceTimer: null,
  members: [],
  invitations: [],
  invitationsLoading: false,
  invitationsError: '',
  activity: [],
  activityPage: 0,
  activityTotalPages: 0,
  activityTotalElements: 0,
  activityLoading: false,
  activityError: '',

  loadTeam: async (boardId, role) => {
    const canManageInvitations = role === 'OWNER'
    set({
      invitationsLoading: canManageInvitations,
      invitationsError: '',
    })
    try {
      const [members, invitations] = await Promise.all([
        apiRequest(`/boards/${boardId}/members`),
        canManageInvitations
          ? apiRequest(`/boards/${boardId}/invitations`)
              .then((items) => ({ items, error: '' }))
              .catch((error) => ({ items: [], error: error.message }))
          : Promise.resolve({ items: [], error: '' }),
      ])
      set({
        members,
        invitations: invitations.items,
        invitationsError: invitations.error,
      })
      await get().loadActivity(boardId, 0)
    } catch (error) {
      set({ conflictFeedback: error.message })
    } finally {
      set({ invitationsLoading: false })
    }
  },

  loadActivity: async (boardId, page = 0) => {
    set({
      activity: [],
      activityPage: page,
      activityTotalPages: 0,
      activityTotalElements: 0,
      activityLoading: true,
      activityError: '',
    })
    try {
      const result = await apiRequest(`/boards/${boardId}/activity?page=${page}&size=10`)
      set({
        activity: result.content,
        activityPage: result.number,
        activityTotalPages: result.totalPages,
        activityTotalElements: result.totalElements,
      })
    } catch (error) {
      set({ activityError: error.message })
    } finally {
      set({ activityLoading: false })
    }
  },

  createInvitation: async (boardId, role) => {
    const invitation = await apiRequest(`/boards/${boardId}/invitations`, {
      method: 'POST',
      body: JSON.stringify({ role }),
    })
    set({
      invitations: [invitation, ...get().invitations],
      invitationsError: '',
    })
    return invitation
  },

  revokeInvitation: async (boardId, invitationId) => {
    await apiRequest(`/boards/${boardId}/invitations/${invitationId}`, { method: 'DELETE' })
    await get().loadTeam(boardId, 'OWNER')
  },

  updateMemberRole: async (boardId, memberId, role) => {
    const updatedMember = await apiRequest(`/boards/${boardId}/members/${memberId}/role`, {
      method: 'PUT',
      body: JSON.stringify({ role }),
    })
    set((state) => ({
      members: state.members.map((member) =>
        member.id === memberId ? updatedMember : member),
    }))
    return updatedMember
  },

  removeTeamMember: async (boardId, memberId) => {
    await apiRequest(`/boards/${boardId}/members/${memberId}/team`, { method: 'DELETE' })
    await get().loadTeam(boardId, 'OWNER')
  },

  acceptInvitation: async (token) => apiRequest(`/invitations/${token}/accept`, {
    method: 'POST',
  }),

  loadBoard: async (boardId) => {
    set({ loading: true, error: '' })
    try {
      const data = await apiRequest(`/boards/${boardId}/kanban`)
      set({
        board: data.board,
        columns: data.columns,
        lastEventSequence: data.lastEventSequence,
        loading: false,
        conflictFeedback: '',
      })
    } catch (error) {
      set({ error: error.message, loading: false })
    }
  },

  createColumn: async (boardId, name) => {
    const snapshot = get().columns
    const temporary = { id: `pending-${crypto.randomUUID()}`, name, position: snapshot.length, cards: [] }
    set({ columns: [...snapshot, temporary], conflictFeedback: '' })
    try {
      await apiRequest(`/boards/${boardId}/columns`, {
        method: 'POST',
        body: JSON.stringify({ name }),
      })
      if (!get().wsConnected) await get().loadBoard(boardId)
    } catch (error) {
      set({ columns: snapshot, conflictFeedback: error.message })
    }
  },

  updateColumn: async (boardId, columnId, name) => {
    const snapshot = get().columns
    set({ columns: snapshot.map((column) =>
      column.id === columnId ? { ...column, name } : column), conflictFeedback: '' })
    try {
      await apiRequest(`/boards/${boardId}/columns/${columnId}`, {
        method: 'PUT',
        body: JSON.stringify({ name }),
      })
      if (!get().wsConnected) await get().loadBoard(boardId)
    } catch (error) {
      set({ columns: snapshot, conflictFeedback: error.message })
    }
  },

  deleteColumn: async (boardId, columnId) => {
    const snapshot = get().columns
    set({ columns: snapshot.filter((column) => column.id !== columnId), conflictFeedback: '' })
    try {
      await apiRequest(`/boards/${boardId}/columns/${columnId}`, { method: 'DELETE' })
      if (!get().wsConnected) await get().loadBoard(boardId)
    } catch (error) {
      set({ columns: snapshot, conflictFeedback: error.message })
    }
  },

  reorderColumns: async (boardId, columnIds) => {
    const snapshot = get().columns
    const reordered = columnIds.map((id) => snapshot.find((column) => column.id === id)).filter(Boolean)
    set({ columns: reordered, conflictFeedback: '' })
    try {
      await apiRequest(`/boards/${boardId}/columns/order`, {
        method: 'PUT',
        body: JSON.stringify({ columnIds }),
      })
      if (!get().wsConnected) await get().loadBoard(boardId)
    } catch (error) {
      set({ columns: snapshot, conflictFeedback: error.message })
    }
  },

  createCard: async (boardId, columnId, card) => {
    const snapshot = get().columns
    const temporary = { id: `pending-${crypto.randomUUID()}`, columnId, ...card,
      priority: card.priority || 'MEDIUM', position: 0 }
    set({
      columns: snapshot.map((column) => column.id === columnId
        ? { ...column, cards: [...column.cards, temporary] }
        : column),
      conflictFeedback: '',
    })
    try {
      await apiRequest(`/boards/${boardId}/columns/${columnId}/cards`, {
        method: 'POST',
        body: JSON.stringify(card),
      })
      if (!get().wsConnected) await get().loadBoard(boardId)
    } catch (error) {
      set({ columns: snapshot, conflictFeedback: error.message })
    }
  },

  updateCard: async (boardId, columnId, cardId, card) => {
    const snapshot = get().columns
    set({
      columns: snapshot.map((column) => column.id === columnId
        ? { ...column, cards: column.cards.map((item) => item.id === cardId ? { ...item, ...card } : item) }
        : column),
      conflictFeedback: '',
    })
    try {
      await apiRequest(`/boards/${boardId}/columns/${columnId}/cards/${cardId}`, {
        method: 'PUT',
        body: JSON.stringify(card),
      })
      if (!get().wsConnected) await get().loadBoard(boardId)
    } catch (error) {
      set({ columns: snapshot, conflictFeedback: error.message })
    }
  },

  deleteCard: async (boardId, columnId, cardId) => {
    const snapshot = get().columns
    set({
      columns: snapshot.map((column) => column.id === columnId
        ? { ...column, cards: column.cards.filter((item) => item.id !== cardId) }
        : column),
      conflictFeedback: '',
    })
    try {
      await apiRequest(`/boards/${boardId}/columns/${columnId}/cards/${cardId}`, {
        method: 'DELETE',
      })
      if (!get().wsConnected) await get().loadBoard(boardId)
    } catch (error) {
      set({ columns: snapshot, conflictFeedback: error.message })
    }
  },

  moveCard: async (boardId, sourceColumnId, cardId, targetColumnId, targetPosition) => {
    const snapshot = get().columns
    const moved = snapshot.flatMap((column) => column.cards)
      .find((card) => card.id === cardId)
    if (!moved) return
    const optimistic = snapshot.map((column) => ({
      ...column,
      cards: column.cards.filter((card) => card.id !== cardId),
    }))
    const target = optimistic.find((column) => column.id === targetColumnId)
    if (target) {
      target.cards.splice(targetPosition, 0, { ...moved, columnId: targetColumnId })
    }
    set({ columns: optimistic, conflictFeedback: '' })
    try {
      await apiRequest(`/boards/${boardId}/columns/${sourceColumnId}/cards/${cardId}/move`, {
        method: 'PUT',
        body: JSON.stringify({ targetColumnId, targetPosition }),
      })
      if (!get().wsConnected) await get().loadBoard(boardId)
    } catch (error) {
      set({ columns: snapshot, conflictFeedback: error.message })
    }
  },

  applyServerEvent: async (event) => {
    if (!event?.eventId || processedEvents.has(event.eventId)) return
    processedEvents.add(event.eventId)
    if (processedEvents.size > 500) {
      const oldest = processedEvents.values().next().value
      processedEvents.delete(oldest)
    }
    if (get().board?.id !== event.boardId) return
    if (event.type === 'MEMBER_ROLE_CHANGED') {
      const currentRole = get().board?.role
      await Promise.all([
        get().loadBoard(event.boardId),
        get().loadTeam(event.boardId, currentRole),
      ])
      return
    }
    const currentSequence = get().lastEventSequence
    if (event.sequence > currentSequence + 1) {
      await get().recoverBoard(event.boardId)
      return
    }
    if (event.sequence <= currentSequence) return
    await get().loadBoard(event.boardId)
  },

  recoverBoard: async (boardId) => {
    await get().loadBoard(boardId)
    const afterSequence = get().lastEventSequence
    try {
      await apiRequest(`/boards/${boardId}/events?afterSequence=${afterSequence}`)
    } catch (error) {
      set({ conflictFeedback: error.message })
    }
  },

  connectRealtime: (boardId) => {
    const token = localStorage.getItem('syncboard-token')
    const existing = get().stompClient
    if (existing && get().subscribedBoardId === boardId) return
    if (existing) existing.deactivate()

    const apiOrigin = import.meta.env.VITE_API_BASE_URL
      ? new URL(API_BASE, window.location.origin)
      : new URL('http://localhost:8080')
    const protocol = apiOrigin.protocol === 'https:' ? 'wss:' : 'ws:'
    const brokerURL = import.meta.env.VITE_WS_URL || `${protocol}//${apiOrigin.host}/ws`
    const client = new Client({
      brokerURL,
      reconnectDelay: 3000,
      connectHeaders: token ? { Authorization: `Bearer ${token}` } : {},
      onConnect: () => {
        set({ wsConnected: true, wsError: '' })
        get().recoverBoard(boardId)
        client.subscribe(`/topic/boards/${boardId}/events`, (message) => {
          get().applyServerEvent(JSON.parse(message.body))
        })
      },
      onDisconnect: () => set({ wsConnected: false }),
      onStompError: (frame) => set({
        wsConnected: false,
        wsError: frame.headers.message || 'WebSocket connection failed',
      }),
      onWebSocketClose: () => set({ wsConnected: false }),
    })
    set({ stompClient: client, subscribedBoardId: boardId })
    client.activate()
    get().startPresence(boardId)
  },

  disconnectRealtime: () => {
    const boardId = get().subscribedBoardId
    const timer = get().presenceTimer
    if (timer) clearInterval(timer)
    if (boardId) {
      const sessionId = get().presenceSessionId
      const token = localStorage.getItem('syncboard-token')
      fetch(`${API_BASE}/boards/${boardId}/presence/session?sessionId=${sessionId}`, {
        method: 'DELETE',
        headers: token ? { Authorization: `Bearer ${token}` } : {},
        keepalive: true,
      }).catch(() => {})
    }
    const client = get().stompClient
    if (client) client.deactivate()
    set({ stompClient: null, subscribedBoardId: null, wsConnected: false, presenceTimer: null, presence: [] })
  },

  startPresence: (boardId) => {
    const sessionId = get().presenceSessionId
    const heartbeat = async () => {
      try {
        await apiRequest(`/boards/${boardId}/presence/heartbeat?sessionId=${sessionId}`, {
          method: 'POST',
        })
        const presence = await apiRequest(`/boards/${boardId}/presence`)
        set({ presence })
      } catch (_) {
      }
    }
    heartbeat()
    const timer = get().presenceTimer
    if (timer) clearInterval(timer)
    set({ presenceTimer: setInterval(heartbeat, 15000) })
  },
}))
