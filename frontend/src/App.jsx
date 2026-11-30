import { useEffect, useState } from 'react'
import { Navigate, NavLink, Route, Routes, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import {
  closestCorners,
  DndContext,
  KeyboardSensor,
  PointerSensor,
  useDroppable,
  useSensor,
  useSensors,
} from '@dnd-kit/core'
import {
  SortableContext,
  sortableKeyboardCoordinates,
  useSortable,
  verticalListSortingStrategy,
} from '@dnd-kit/sortable'
import { CSS } from '@dnd-kit/utilities'
import { apiRequest } from './api'
import { useAuthStore, useKanbanStore } from './store'

function AuthPage({ mode }) {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const setAuth = useAuthStore((state) => state.setAuth)
  const [form, setForm] = useState({ email: '', password: '', displayName: '' })
  const [error, setError] = useState('')
  const registering = mode === 'register'
  const inviteToken = searchParams.get('invite')
  const inviteQuery = inviteToken ? `?invite=${encodeURIComponent(inviteToken)}` : ''

  async function submit(event) {
    event.preventEvent?.()
    event.preventDefault()
    setError('')
    try {
      const payload = registering
        ? form
        : { email: form.email, password: form.password }
      const auth = await apiRequest(`/auth/${registering ? 'register' : 'login'}`, {
        method: 'POST',
        body: JSON.stringify(payload),
      })
      setAuth(auth)
      navigate(inviteToken ? `/invite/${encodeURIComponent(inviteToken)}` : '/')
    } catch (err) {
      setError(err.message)
    }
  }

  return (
    <main className="min-h-screen flex items-center justify-center px-4">
      <form onSubmit={submit} className="w-full max-w-md rounded-2xl bg-white p-8 shadow-lg">
        <h1 className="mb-6 text-3xl font-bold text-slate-900">
          {registering ? 'Create your account' : 'Welcome back'}
        </h1>
        {registering && (
          <label className="mb-4 block text-sm font-medium text-slate-700">
            Display name
            <input className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2" required
              value={form.displayName}
              onChange={(event) => setForm({ ...form, displayName: event.target.value })} />
          </label>
        )}
        <label className="mb-4 block text-sm font-medium text-slate-700">
          Email
          <input className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2" type="email" required
            value={form.email}
            onChange={(event) => setForm({ ...form, email: event.target.value })} />
        </label>
        <label className="mb-4 block text-sm font-medium text-slate-700">
          Password
          <input className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2" type="password" required
            value={form.password}
            onChange={(event) => setForm({ ...form, password: event.target.value })} />
        </label>
        {error && <p className="mb-4 text-sm text-red-600">{error}</p>}
        <button className="w-full rounded-lg bg-indigo-600 px-4 py-2 font-semibold text-white hover:bg-indigo-700">
          {registering ? 'Register' : 'Login'}
        </button>
        <p className="mt-5 text-center text-sm text-slate-600">
          {registering ? 'Already have an account?' : 'Need an account?'}{' '}
          <NavLink className="font-semibold text-indigo-600"
            to={`${registering ? '/login' : '/register'}${inviteQuery}`}>
            {registering ? 'Login' : 'Register'}
          </NavLink>
        </p>
      </form>
    </main>
  )
}

function ProtectedRoute({ children }) {
  const token = useAuthStore((state) => state.token)
  return token ? children : <Navigate to="/login" replace />
}

function Layout({ children }) {
  const user = useAuthStore((state) => state.user)
  const logout = useAuthStore((state) => state.logout)
  const navigate = useNavigate()

  function signOut() {
    logout()
    navigate('/login')
  }

  return (
    <div className="min-h-screen">
      <header className="border-b border-slate-200 bg-white">
        <div className="mx-auto flex max-w-6xl items-center justify-between px-6 py-4">
          <NavLink to="/" className="text-xl font-bold text-indigo-700">SyncBoard</NavLink>
          <div className="flex items-center gap-4 text-sm">
            <span className="text-slate-600">{user?.displayName}</span>
            <button onClick={signOut} className="rounded-lg border border-slate-300 px-3 py-1.5 hover:bg-slate-50">
              Logout
            </button>
          </div>
        </div>
      </header>
      {children}
    </div>
  )
}

function Dashboard() {
  const [boards, setBoards] = useState([])
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [visibility, setVisibility] = useState('PRIVATE')
  const [error, setError] = useState('')

  async function load() {
    try {
      setBoards(await apiRequest('/boards'))
    } catch (err) {
      setError(err.message)
    }
  }

  useEffect(() => { load() }, [])

  async function createBoard(event) {
    event.preventDefault()
    setError('')
    try {
      await apiRequest('/boards', {
        method: 'POST',
        body: JSON.stringify({ name, description, visibility }),
      })
      setName('')
      setDescription('')
      await load()
    } catch (err) {
      setError(err.message)
    }
  }

  async function deleteBoard(id) {
    if (!window.confirm('Delete this board?')) return
    try {
      await apiRequest(`/boards/${id}`, { method: 'DELETE' })
      await load()
    } catch (err) {
      setError(err.message)
    }
  }

  return (
    <Layout>
      <main className="mx-auto max-w-6xl px-6 py-8">
        <div className="grid gap-8 lg:grid-cols-[320px_1fr]">
          <form onSubmit={createBoard} className="h-fit rounded-xl bg-white p-5 shadow">
            <h2 className="mb-4 text-lg font-bold">Create board</h2>
            <input className="mb-3 w-full rounded-lg border border-slate-300 px-3 py-2"
              placeholder="Board name" value={name} required maxLength={120}
              onChange={(event) => setName(event.target.value)} />
            <textarea className="mb-3 w-full rounded-lg border border-slate-300 px-3 py-2"
              placeholder="Description" value={description} maxLength={1000}
              onChange={(event) => setDescription(event.target.value)} />
            <select className="mb-4 w-full rounded-lg border border-slate-300 px-3 py-2"
              value={visibility} onChange={(event) => setVisibility(event.target.value)}>
              <option value="PRIVATE">Private</option>
              <option value="PUBLIC">Public</option>
            </select>
            {error && <p className="mb-3 text-sm text-red-600">{error}</p>}
            <button className="w-full rounded-lg bg-indigo-600 px-4 py-2 font-semibold text-white">Create</button>
          </form>
          <section>
            <h1 className="mb-5 text-2xl font-bold">My boards</h1>
            {boards.length === 0 && <p className="text-slate-500">No boards yet.</p>}
            <div className="grid gap-4 sm:grid-cols-2">
              {boards.map((board) => (
                <article key={board.id} className="rounded-xl bg-white p-5 shadow">
                  <NavLink to={`/boards/${board.id}`} className="block">
                    <h2 className="text-lg font-bold text-slate-900">{board.name}</h2>
                    <p className="mt-1 min-h-10 text-sm text-slate-600">{board.description || 'No description'}</p>
                  </NavLink>
                  <div className="mt-4 flex items-center justify-between">
                    <span className="rounded-full bg-slate-100 px-2 py-1 text-xs font-medium">{board.visibility}</span>
                    {board.role === 'OWNER' && (
                      <button onClick={() => deleteBoard(board.id)} className="text-sm font-medium text-red-600">Delete</button>
                    )}
                  </div>
                </article>
              ))}
            </div>
          </section>
        </div>
      </main>
    </Layout>
  )
}

function SortableCard({ card, columnId, canWrite, startEditCard, deleteCard, boardId }) {
  const { attributes, listeners, setActivatorNodeRef, setNodeRef, transform, transition, isDragging } = useSortable({
    id: card.id,
    data: { type: 'card', columnId },
  })
  const style = {
    transform: CSS.Transform.toString(transform),
    transition,
    opacity: isDragging ? 0.5 : 1,
  }
  const priorityColor = {
    LOW: 'bg-slate-100 text-slate-700',
    MEDIUM: 'bg-blue-100 text-blue-700',
    HIGH: 'bg-orange-100 text-orange-700',
    URGENT: 'bg-red-100 text-red-700',
  }[card.priority]

  return (
    <article ref={setNodeRef} style={style}
      className="rounded-lg border border-slate-200 bg-white p-3 shadow-sm">
      <div ref={setActivatorNodeRef} {...attributes} {...listeners} className="cursor-grab active:cursor-grabbing">
        <div className="flex items-start justify-between gap-2">
          <h3 className="font-semibold text-slate-900">{card.title}</h3>
          <span className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${priorityColor}`}>{card.priority}</span>
        </div>
        {card.description && <p className="mt-2 line-clamp-3 text-sm text-slate-600">{card.description}</p>}
      </div>
      {canWrite && (
        <div className="mt-3 flex gap-3 text-xs font-semibold">
          <button type="button" onClick={() => startEditCard(card)}
            className="text-indigo-600">Edit</button>
          <button type="button"
            onClick={() => {
              if (window.confirm('Delete this card?')) deleteCard(boardId, columnId, card.id)
            }}
            className="text-red-600">Delete</button>
        </div>
      )}
    </article>
  )
}

function KanbanColumn({
  column,
  canWrite,
  editingColumn,
  setEditingColumn,
  updateColumn,
  deleteColumn,
  boardId,
  setCardFormColumn,
  setEditingCard,
  setCardForm,
  startEditCard,
  deleteCard,
}) {
  const { attributes, listeners, setNodeRef, transform, transition, isDragging } = useSortable({
    id: column.id,
    data: { type: 'column' },
  })
  const { setNodeRef: setDropRef } = useDroppable({ id: `column-drop-${column.id}`, data: { columnId: column.id } })
  const style = {
    transform: CSS.Transform.toString(transform),
    transition,
    opacity: isDragging ? 0.6 : 1,
  }
  const [name, setName] = useState(column.name)

  useEffect(() => setName(column.name), [column.name])

  return (
    <section ref={(node) => { setNodeRef(node); setDropRef(node) }} style={style}
      className="w-[300px] shrink-0 rounded-xl bg-slate-100 p-3">
      <div className="mb-3 flex items-center justify-between gap-2">
        {editingColumn === column.id ? (
          <form className="flex flex-1 gap-2"
            onSubmit={async (event) => {
              event.preventDefault()
              await updateColumn(boardId, column.id, name)
              setEditingColumn(null)
            }}>
            <input className="min-w-0 flex-1 rounded border border-slate-300 px-2 py-1"
              value={name} maxLength={120}
              onChange={(event) => setName(event.target.value)} />
            <button className="text-sm font-semibold text-indigo-600">Save</button>
          </form>
        ) : (
          <h2 {...attributes} {...listeners} className="cursor-grab text-sm font-bold text-slate-800">
            {column.name} <span className="ml-1 text-slate-400">{column.cards.length}</span>
          </h2>
        )}
        {canWrite && editingColumn !== column.id && (
          <div className="flex gap-2 text-xs font-semibold">
            <button onClick={() => setEditingColumn(column.id)} className="text-indigo-600">Edit</button>
            <button
              onClick={() => {
                if (window.confirm('Delete this column and its cards?')) deleteColumn(boardId, column.id)
              }}
              className="text-red-600">Delete</button>
          </div>
        )}
      </div>
      <SortableContext items={column.cards.map((card) => card.id)} strategy={verticalListSortingStrategy}>
        <div className="min-h-10 space-y-2">
          {column.cards.map((card) => (
            <SortableCard key={card.id} card={card} columnId={column.id}
              canWrite={canWrite} startEditCard={startEditCard} deleteCard={deleteCard} boardId={boardId} />
          ))}
        </div>
      </SortableContext>
      {canWrite && (
        <button onClick={() => {
          setEditingCard(null)
          setCardForm({ title: '', description: '', priority: 'MEDIUM' })
          setCardFormColumn(column.id)
        }} className="mt-3 w-full rounded-lg border border-dashed border-slate-300 py-2 text-sm font-semibold text-slate-600 hover:bg-white">
          + Add card
        </button>
      )}
    </section>
  )
}

function TeamPanel({ boardId, board, presence }) {
  const { members, invitations, activity, loadTeam, createInvitation,
    revokeInvitation, updateMemberRole, removeTeamMember, loadActivity,
    activityPage, activityTotalPages, activityTotalElements, activityLoading, activityError,
    invitationsLoading, invitationsError } = useKanbanStore()
  const [role, setRole] = useState('EDITOR')
  const [message, setMessage] = useState('')
  const [memberMessage, setMemberMessage] = useState('')
  const [memberMessageIsError, setMemberMessageIsError] = useState(false)
  const [updatingMemberId, setUpdatingMemberId] = useState(null)

  useEffect(() => { loadTeam(boardId, board.role) }, [boardId, board.role, loadTeam])

  async function changeMemberRole(member, nextRole) {
    setUpdatingMemberId(member.id)
    setMemberMessage('')
    try {
      await updateMemberRole(boardId, member.id, nextRole)
      setMemberMessage(`${member.displayName}'s role changed to ${nextRole.toLowerCase()}.`)
      setMemberMessageIsError(false)
      await loadActivity(boardId, 0)
    } catch (error) {
      setMemberMessage(error.message)
      setMemberMessageIsError(true)
    } finally {
      setUpdatingMemberId(null)
    }
  }

  async function generateInvitation(event) {
    event.preventDefault()
    setMessage('')
    try {
      const invitation = await createInvitation(boardId, role)
      const link = `${window.location.origin}/invite/${invitation.token}`
      await navigator.clipboard?.writeText(link)
      setMessage(`Invitation link copied: ${link}`)
    } catch (error) {
      setMessage(error.message)
    }
  }

  async function copyInvitation(invitation) {
    const link = `${window.location.origin}/invite/${invitation.token}`
    try {
      await navigator.clipboard?.writeText(link)
      setMessage(`Invitation link copied: ${link}`)
    } catch (error) {
      setMessage(error.message)
    }
  }

  return (
    <div className="mt-6 grid gap-4 lg:grid-cols-[1fr_1fr_1fr]">
      <section className="rounded-xl bg-white p-5 shadow">
        <h2 className="mb-4 text-lg font-bold">Members</h2>
        {members.map((member) => (
          <div key={member.id} className="mb-3 flex items-center justify-between gap-3">
            <div className="flex items-center gap-2">
              <span className="grid h-8 w-8 place-items-center rounded-full bg-indigo-100 text-xs font-bold text-indigo-700">
                {member.displayName?.slice(0, 2).toUpperCase()}
              </span>
              <div>
                <p className="text-sm font-semibold">{member.displayName}</p>
                <p className="text-xs text-slate-500">{member.email}</p>
              </div>
            </div>
            {board.role === 'OWNER' && (
              <select
                className="rounded border border-slate-300 px-2 py-1 text-xs"
                aria-label={`Role for ${member.displayName}`}
                value={member.role}
                disabled={updatingMemberId === member.id}
                onChange={(event) => changeMemberRole(member, event.target.value)}>
                <option value="EDITOR">EDITOR</option>
                <option value="VIEWER">VIEWER</option>
              </select>
            )}
          </div>
        ))}
        {board.role !== 'OWNER' && (
          <p className="mt-2 text-xs text-slate-500">
            Only the board owner can assign or change member roles.
          </p>
        )}
        {memberMessage && (
          <p role={memberMessageIsError ? 'alert' : 'status'}
            className={`mt-2 text-sm ${memberMessageIsError ? 'text-red-600' : 'text-emerald-700'}`}>
            {memberMessage}
          </p>
        )}
        {presence.length > 0 && (
          <p className="mt-4 border-t border-slate-100 pt-3 text-xs text-slate-500">
            Online now: {presence.map((person) => person.displayName).join(', ')}
          </p>
        )}
        {board.role === 'OWNER' && members.map((member) => (
          <button key={`remove-${member.id}`}
            onClick={() => {
              if (window.confirm(`Remove ${member.displayName}?`)) removeTeamMember(boardId, member.id)
            }}
            className="mr-2 mt-2 text-xs font-semibold text-red-600">
            Remove {member.displayName}
          </button>
        ))}
      </section>

      <section className="rounded-xl bg-white p-5 shadow">
        <h2 className="mb-4 text-lg font-bold">Invitations</h2>
        {board.role === 'OWNER' && (
          <form onSubmit={generateInvitation} className="mb-4 flex gap-2">
            <select className="rounded border border-slate-300 px-2 py-2 text-sm"
              value={role} onChange={(event) => setRole(event.target.value)}>
              <option value="EDITOR">Editor</option>
              <option value="VIEWER">Viewer</option>
            </select>
            <button className="rounded bg-indigo-600 px-3 py-2 text-sm font-semibold text-white">
              Copy link
            </button>
          </form>
        )}
        {message && <p className="mb-3 break-all text-xs text-slate-600">{message}</p>}
        {board.role !== 'OWNER' ? (
          <p className="text-sm text-slate-500">Only the board owner can create and manage invitations.</p>
        ) : invitationsLoading ? (
          <p className="text-sm text-slate-500">Loading invitations...</p>
        ) : invitationsError ? (
          <p role="alert" className="text-sm text-red-600">{invitationsError}</p>
        ) : invitations.length === 0 ? (
          <p className="rounded-lg border border-dashed border-slate-200 px-3 py-5 text-center text-sm text-slate-500">
            No invitations yet. Create a link above to invite someone to this board.
          </p>
        ) : (
          <div className="space-y-2">
            {invitations.map((invitation) => {
              const expired = Date.parse(invitation.expiresAt) <= Date.now()
              const status = invitation.acceptedAt
                ? 'Accepted'
                : invitation.revokedAt
                  ? 'Revoked'
                  : expired
                    ? 'Expired'
                    : 'Active'
              const active = status === 'Active'
              return (
                <div key={invitation.id} className="rounded-lg border border-slate-200 p-3">
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-sm font-semibold text-slate-800">{invitation.role}</span>
                    <span className={`rounded-full px-2 py-1 text-[10px] font-bold ${
                      active ? 'bg-green-50 text-green-700' : 'bg-slate-100 text-slate-600'
                    }`}>{status}</span>
                  </div>
                  <p className="mt-1 text-xs text-slate-500">
                    Expires {new Date(invitation.expiresAt).toLocaleString()}
                  </p>
                  {active && (
                    <div className="mt-3 flex gap-3 text-xs font-semibold">
                      <button type="button" onClick={() => copyInvitation(invitation)} className="text-indigo-600">
                        Copy link
                      </button>
                      <button type="button" onClick={() => revokeInvitation(boardId, invitation.id)} className="text-red-600">
                        Revoke
                      </button>
                    </div>
                  )}
                </div>
              )
            })}
          </div>
        )}
      </section>

      <section className="rounded-xl bg-white p-5 shadow lg:col-span-3">
        <div className="mb-5 flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="text-lg font-bold text-slate-900">Activity</h2>
            <p className="mt-1 text-sm text-slate-500">
              {activityTotalElements} {activityTotalElements === 1 ? 'update' : 'updates'} on this board
            </p>
          </div>
          {activityTotalPages > 1 && (
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => loadActivity(boardId, activityPage - 1)}
                disabled={activityLoading || activityPage === 0}
                className="rounded-lg border border-slate-200 px-3 py-1.5 text-sm font-medium text-slate-700 hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-40">
                Previous
              </button>
              <span className="min-w-20 text-center text-sm text-slate-500">
                Page {activityPage + 1} of {activityTotalPages}
              </span>
              <button
                type="button"
                onClick={() => loadActivity(boardId, activityPage + 1)}
                disabled={activityLoading || activityPage + 1 >= activityTotalPages}
                className="rounded-lg border border-slate-200 px-3 py-1.5 text-sm font-medium text-slate-700 hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-40">
                Next
              </button>
            </div>
          )}
        </div>
        {activityError && <p role="alert" className="rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">{activityError}</p>}
        {activityLoading ? (
          <p className="py-6 text-center text-sm text-slate-500">Loading activity...</p>
        ) : activity.length === 0 ? (
          <div className="rounded-lg border border-dashed border-slate-200 px-4 py-8 text-center">
            <p className="text-sm font-medium text-slate-700">No activity yet</p>
            <p className="mt-1 text-sm text-slate-500">Board changes will show up here.</p>
          </div>
        ) : (
          <ol className="divide-y divide-slate-100">
            {activity.map((item) => (
              <li key={item.id} className="flex gap-3 py-3 first:pt-0 last:pb-0">
                <span className="mt-1.5 h-2.5 w-2.5 shrink-0 rounded-full bg-indigo-500 ring-4 ring-indigo-50" />
                <div className="min-w-0 flex-1">
                  <p className="text-sm font-medium text-slate-800">{item.description}</p>
                  <p className="mt-1 text-xs text-slate-500">
                    {item.actorName ? `${item.actorName} · ` : ''}
                    {new Date(item.createdAt).toLocaleString()}
                  </p>
                </div>
              </li>
            ))}
          </ol>
        )}
      </section>
    </div>
  )
}

function InvitationAcceptPage() {
  const { token } = useParams()
  const navigate = useNavigate()
  const acceptInvitation = useKanbanStore((state) => state.acceptInvitation)
  const authToken = useAuthStore((state) => state.token)
  const user = useAuthStore((state) => state.user)
  const logout = useAuthStore((state) => state.logout)
  const [status, setStatus] = useState('')
  const [accepting, setAccepting] = useState(false)

  async function accept() {
    setAccepting(true)
    setStatus('')
    try {
      const member = await acceptInvitation(token)
      setStatus(`You joined the board as ${member.role}.`)
      setTimeout(() => navigate('/'), 1200)
    } catch (error) {
      setStatus(error.message)
    } finally {
      setAccepting(false)
    }
  }

  function useAnotherAccount() {
    logout()
    navigate(`/register?invite=${encodeURIComponent(token)}`)
  }

  return (
    <main className="flex min-h-screen items-center justify-center px-4">
      <div className="w-full max-w-md rounded-2xl bg-white p-8 text-center shadow-lg">
        <div className="mx-auto mb-4 grid h-12 w-12 place-items-center rounded-full bg-indigo-100 text-xl text-indigo-700">+</div>
        <h1 className="mb-2 text-2xl font-bold text-slate-900">You’re invited</h1>
        {!authToken ? (
          <>
            <p className="mb-6 text-sm leading-6 text-slate-600">
              Create an account or sign in to review and accept this board invitation.
            </p>
            <div className="grid gap-3">
              <NavLink to={`/register?invite=${encodeURIComponent(token)}`}
                className="rounded-lg bg-indigo-600 px-4 py-2.5 font-semibold text-white hover:bg-indigo-700">
                Create account
              </NavLink>
              <NavLink to={`/login?invite=${encodeURIComponent(token)}`}
                className="rounded-lg border border-slate-300 px-4 py-2.5 font-semibold text-slate-700 hover:bg-slate-50">
                I already have an account
              </NavLink>
            </div>
          </>
        ) : (
          <>
            <p className="mb-6 text-sm leading-6 text-slate-600">
              Signed in as <span className="font-semibold text-slate-800">{user?.email}</span>.
              Confirm to join with this account, or switch accounts first.
            </p>
            <div className="grid gap-3">
              <button type="button" onClick={accept} disabled={accepting}
                className="rounded-lg bg-indigo-600 px-4 py-2.5 font-semibold text-white hover:bg-indigo-700 disabled:opacity-50">
                {accepting ? 'Joining board...' : 'Accept invitation'}
              </button>
              <button type="button" onClick={useAnotherAccount}
                className="rounded-lg border border-slate-300 px-4 py-2.5 font-semibold text-slate-700 hover:bg-slate-50">
                Use another account
              </button>
            </div>
          </>
        )}
        {status && <p role="status" className="mt-4 text-sm text-slate-600">{status}</p>}
      </div>
    </main>
  )
}

function BoardView() {
  const { boardId } = useParams()
  const { board, columns, loading, error, loadBoard, createColumn, updateColumn, deleteColumn,
    reorderColumns, createCard, updateCard, deleteCard, moveCard,
    connectRealtime, disconnectRealtime, wsConnected, wsError, conflictFeedback, presence } = useKanbanStore()
  const [newColumnName, setNewColumnName] = useState('')
  const [editingColumn, setEditingColumn] = useState(null)
  const [editingCard, setEditingCard] = useState(null)
  const [cardFormColumn, setCardFormColumn] = useState(null)
  const [cardForm, setCardForm] = useState({ title: '', description: '', priority: 'MEDIUM' })

  const sensors = useSensors(
    useSensor(PointerSensor),
    useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates }),
  )

  useEffect(() => {
    loadBoard(boardId)
    connectRealtime(boardId)
    return () => disconnectRealtime()
  }, [boardId, loadBoard, connectRealtime, disconnectRealtime])

  const canWrite = board?.role === 'OWNER' || board?.role === 'EDITOR'

  async function addColumn(event) {
    event.preventDefault()
    await createColumn(boardId, newColumnName)
    setNewColumnName('')
  }

  async function saveCard(event) {
    event.preventDefault()
    if (editingCard) {
      await updateCard(boardId, editingCard.columnId, editingCard.id, cardForm)
      setEditingCard(null)
    } else if (cardFormColumn) {
      await createCard(boardId, cardFormColumn, cardForm)
      setCardFormColumn(null)
    }
    setCardForm({ title: '', description: '', priority: 'MEDIUM' })
  }

  function startEditCard(card) {
    setEditingCard({ id: card.id, columnId: card.columnId })
    setCardForm({ title: card.title, description: card.description || '', priority: card.priority })
  }

  async function handleDragEnd({ active, over }) {
    if (!over || !canWrite) return
    const activeType = active.data.current?.type
    if (activeType === 'column') {
      const oldIndex = columns.findIndex((column) => column.id === active.id)
      const newIndex = columns.findIndex((column) => column.id === over.id)
      if (oldIndex >= 0 && newIndex >= 0 && oldIndex !== newIndex) {
        const ordered = [...columns]
        const [moved] = ordered.splice(oldIndex, 1)
        ordered.splice(newIndex, 0, moved)
        await reorderColumns(boardId, ordered.map((column) => column.id))
      }
      return
    }

    const sourceColumnId = active.data.current?.columnId
    let targetColumnId = over.data.current?.columnId || over.id
    let targetColumn = columns.find((column) => column.id === targetColumnId)
    if (!targetColumn) targetColumn = columns.find((column) =>
      column.cards.some((card) => card.id === over.id))
    if (!targetColumn) return
    targetColumnId = targetColumn.id

    const targetIndex = targetColumn.cards.findIndex((card) => card.id === over.id)
    const targetPosition = targetIndex >= 0 ? targetIndex : targetColumn.cards.length
    await moveCard(boardId, sourceColumnId, active.id, targetColumnId, targetPosition)
  }

  if (error) return <Layout><main className="mx-auto max-w-6xl p-8 text-red-600">{error}</main></Layout>
  if (loading || !board) return <Layout><main className="mx-auto max-w-6xl p-8">Loading board...</main></Layout>

  return (
    <Layout>
      <main className="mx-auto max-w-[1600px] px-6 py-8">
        <NavLink to="/" className="text-sm font-semibold text-indigo-600">← Back to boards</NavLink>
        <div className="mt-4 flex items-end justify-between gap-4">
          <div>
            <h1 className="text-3xl font-bold text-slate-900">{board.name}</h1>
            <p className="mt-1 text-sm text-slate-500">{board.ownerName} · {board.role || 'PUBLIC'} · {board.visibility}</p>
            <p className={`mt-1 text-xs font-semibold ${wsConnected ? 'text-emerald-600' : 'text-amber-600'}`}>
              {wsConnected ? 'Live updates connected' : (wsError || 'Reconnecting live updates...')}
            </p>
            {presence.length > 0 && (
              <p className="mt-2 text-xs text-slate-500">
                Online: {presence.map((person) =>
                  `${person.displayName}${person.sessionCount > 1 ? ` (${person.sessionCount})` : ''}`
                ).join(', ')}
              </p>
            )}
            {conflictFeedback && (
              <p className="mt-2 rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
                {conflictFeedback}
              </p>
            )}
          </div>
          {canWrite && (
            <form onSubmit={addColumn} className="flex gap-2">
              <input className="rounded-lg border border-slate-300 px-3 py-2" placeholder="Column name"
                value={newColumnName} maxLength={120} required
                onChange={(event) => setNewColumnName(event.target.value)} />
              <button className="rounded-lg bg-indigo-600 px-4 py-2 font-semibold text-white">Add column</button>
            </form>
          )}
        </div>

        <DndContext sensors={sensors} collisionDetection={closestCorners} onDragEnd={handleDragEnd}>
          <SortableContext items={columns.map((column) => column.id)} strategy={verticalListSortingStrategy}>
            <div className="mt-6 flex items-start gap-4 overflow-x-auto pb-6">
              {columns.map((column) => (
                <KanbanColumn
                key={column.id}
                column={column}
                canWrite={canWrite}
                editingColumn={editingColumn}
                setEditingColumn={setEditingColumn}
                updateColumn={updateColumn}
                deleteColumn={deleteColumn}
                boardId={boardId}
                setCardFormColumn={setCardFormColumn}
                setEditingCard={setEditingCard}
                setCardForm={setCardForm}
                startEditCard={startEditCard}
                deleteCard={deleteCard}
                />
              ))}
            </div>
          </SortableContext>
        </DndContext>

        <TeamPanel boardId={boardId} board={board} presence={presence} />

        {(cardFormColumn || editingCard) && canWrite && (
          <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/40 px-4">
            <form onSubmit={saveCard} className="w-full max-w-md rounded-xl bg-white p-6 shadow-xl">
              <h2 className="mb-4 text-xl font-bold">{editingCard ? 'Edit card' : 'Create card'}</h2>
              <input className="mb-3 w-full rounded-lg border border-slate-300 px-3 py-2"
                placeholder="Card title" value={cardForm.title} maxLength={160} required
                onChange={(event) => setCardForm({ ...cardForm, title: event.target.value })} />
              <textarea className="mb-3 w-full rounded-lg border border-slate-300 px-3 py-2"
                placeholder="Description" value={cardForm.description} maxLength={4000}
                onChange={(event) => setCardForm({ ...cardForm, description: event.target.value })} />
              <select className="mb-4 w-full rounded-lg border border-slate-300 px-3 py-2"
                value={cardForm.priority} onChange={(event) => setCardForm({ ...cardForm, priority: event.target.value })}>
                <option value="LOW">Low</option>
                <option value="MEDIUM">Medium</option>
                <option value="HIGH">High</option>
                <option value="URGENT">Urgent</option>
              </select>
              <div className="flex justify-end gap-2">
                <button type="button" onClick={() => { setCardFormColumn(null); setEditingCard(null) }}
                  className="rounded-lg border border-slate-300 px-4 py-2">Cancel</button>
                <button className="rounded-lg bg-indigo-600 px-4 py-2 font-semibold text-white">Save</button>
              </div>
            </form>
          </div>
        )}
      </main>
    </Layout>
  )
}

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<AuthPage mode="login" />} />
      <Route path="/register" element={<AuthPage mode="register" />} />
      <Route path="/" element={<ProtectedRoute><Dashboard /></ProtectedRoute>} />
      <Route path="/boards/:boardId" element={<ProtectedRoute><BoardView /></ProtectedRoute>} />
      <Route path="/invite/:token" element={<InvitationAcceptPage />} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
