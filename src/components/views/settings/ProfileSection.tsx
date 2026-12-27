import SafeImage from '../../SafeImage'
import { useEffect, useRef, useState } from 'react'
import { appDataDir, join } from '@tauri-apps/api/path'
import { exists, readFile, readTextFile, writeFile, remove, mkdir } from '@tauri-apps/plugin-fs'
import { pickVisual } from '../../../lib/media'
import { imageMime } from './helpers'
import { useI18n } from '../../../i18n'
import AvatarCropModal from '../../AvatarCropModal'
import { DEFAULT_FRAME, frameStyle, normalizeFrame, type ImageFrame } from '../../../lib/imageFrame'
import { LOOK_DEFAULTS, patchProfileFile, type LookKind, type ProfileLook, type ProfileLooks } from '../../../lib/profile'
import { LookLayers, ProfileBanner } from '../../ProfileLook'
import ProfileLookEditor from '../../ProfileLookEditor'
import DefaultAvatar from '../../DefaultAvatar'
import GreetingNick from '../../GreetingNick'
import GreetingGradientEditor from '../../GreetingGradientEditor'
import { useGreetingGradient } from '../../../hooks/useGreetingGradient'
import '../../GreetingGradientEditor.css'

type AvatarShape = 'circle' | 'square'

interface ProfileSettings {
  avatarFile?: string
  avatarShape?: AvatarShape
  /* Кадр аватарки: файл не пересохраняется, поэтому кадр можно поменять в любой момент */
  avatarFrame?: ImageFrame
}

/* Открытое окно кадрирования: новый файл (ещё не сохранён) или уже установленная аватарка */
interface CropState {
  src: string
  frame: ImageFrame
  pending?: { bytes: Uint8Array; ext: string }
}

interface ProfileSectionProps {
  currentNickname: string
  onSaveNickname: (nickname: string) => void
  looks?: ProfileLooks
}

const lookModeKey = (look: ProfileLook | null | undefined) => `look.mode_${look?.mode ?? 'none'}`

export default function ProfileSection({ currentNickname, onSaveNickname, looks }: ProfileSectionProps) {
  const { t } = useI18n()
  const [nickname, setNickname] = useState(currentNickname)
  const [isSaved, setIsSaved] = useState(false)
  const [avatarShape, setAvatarShape] = useState<AvatarShape>('circle')
  const [avatarUrl, setAvatarUrl] = useState<string | null>(null)
  const [avatarFile, setAvatarFile] = useState<string | null>(null)
  const [isProfileLoading, setIsProfileLoading] = useState(true)
  const [isSavingAvatar, setIsSavingAvatar] = useState(false)
  const [avatarFrame, setAvatarFrame] = useState<ImageFrame>(DEFAULT_FRAME)
  const [crop, setCrop] = useState<CropState | null>(null)
  const [lookEditor, setLookEditor] = useState<LookKind | null>(null)
  const [greetEditor, setGreetEditor] = useState(false)
  const greetGradient = useGreetingGradient()

  const profileDirRef = useRef<string | null>(null)
  const avatarUrlRef = useRef<string | null>(null)

  /* Ник поменялся снаружи — подтягиваем его в поле ввода */
  const [prevNickname, setPrevNickname] = useState(currentNickname)
  if (currentNickname !== prevNickname) {
    setPrevNickname(currentNickname)
    setNickname(currentNickname)
  }

  const getProfileDir = async () => {
    if (profileDirRef.current) return profileDirRef.current

    const appDir = await appDataDir()
    const playlyDir = await join(appDir, 'playly')
    const profileDir = await join(playlyDir, 'profile')

    await mkdir(profileDir, { recursive: true })

    profileDirRef.current = profileDir
    return profileDir
  }

  const notifyProfileUpdated = () => {
    window.dispatchEvent(new Event('playly-profile-updated'))
  }

  const writeProfile = async (patch: {
    avatarFile?: string | null
    avatarShape?: AvatarShape | null
    avatarFrame?: ImageFrame | null
  }) => {
    /* Через общую очередь profile.json — фон карточки и баннер пишутся туда же */
    await patchProfileFile({
      avatarShape: patch.avatarShape,
      avatarFile: patch.avatarFile === '' ? null : patch.avatarFile,
      avatarFrame: patch.avatarFrame,
    })
  }

  useEffect(() => {
    let cancelled = false

    const loadProfile = async () => {
      try {
        const profileDir = await getProfileDir()
        const profileFile = await join(profileDir, 'profile.json')

        if (await exists(profileFile)) {
          const raw = await readTextFile(profileFile)
          const data = JSON.parse(raw) as ProfileSettings

          if (!cancelled) {
            setAvatarShape(data.avatarShape === 'square' ? 'square' : 'circle')
            setAvatarFrame(normalizeFrame(data.avatarFrame))
          }

          if (data.avatarFile) {
            const filePath =
              data.avatarFile.includes('/') || data.avatarFile.includes('\\')
                ? data.avatarFile
                : await join(profileDir, data.avatarFile)

            if (await exists(filePath)) {
              const bytes = await readFile(filePath)

              if (!cancelled) {
                if (avatarUrlRef.current) URL.revokeObjectURL(avatarUrlRef.current)

                const url = URL.createObjectURL(
                  new Blob([bytes as unknown as BlobPart], { type: imageMime(filePath) })
                )

                avatarUrlRef.current = url
                setAvatarUrl(url)
                setAvatarFile(data.avatarFile)
              }
            }
          }
        }
      } catch (e) {
        console.error('Ошибка загрузки профиля:', e)
      } finally {
        if (!cancelled) setIsProfileLoading(false)
      }
    }

    loadProfile()

    return () => {
      cancelled = true
    }
  }, [])

  useEffect(() => {
    return () => {
      if (avatarUrlRef.current) URL.revokeObjectURL(avatarUrlRef.current)
    }
  }, [])

  const handleSaveNickname = async () => {
    if (nickname.trim()) {
      setIsSaved(true)
      await onSaveNickname(nickname.trim())
      setTimeout(() => setIsSaved(false), 1500)
    }
  }

  const handleAvatarShapeChange = async (shape: AvatarShape) => {
    setAvatarShape(shape)
    try {
      await writeProfile({ avatarShape: shape })
      notifyProfileUpdated()
    } catch (e) {
      console.error('Ошибка сохранения формы аватарки:', e)
    }
  }

  const handleUploadAvatar = async () => {
    if (isSavingAvatar) return
    setIsSavingAvatar(true)

    try {
      /* Видео сразу превращается в GIF в отдельном окне */
      const picked = await pickVisual({ filterName: t('settings.profile.imagesFilter'), purpose: 'avatar' })
      if (!picked) return

      const { bytes, ext } = picked
      const src = URL.createObjectURL(
        new Blob([bytes as unknown as BlobPart], { type: imageMime(`a.${ext}`) })
      )
      /* Сначала кадрирование — файл сохраняется только после подтверждения */
      setCrop({ src, frame: DEFAULT_FRAME, pending: { bytes, ext } })
    } catch (e) {
      console.error('Ошибка загрузки аватара:', e)
    } finally {
      setIsSavingAvatar(false)
    }
  }

  const handleCropCancel = () => {
    if (crop?.pending) URL.revokeObjectURL(crop.src)
    setCrop(null)
  }

  const handleCropSave = async (frame: ImageFrame) => {
    const current = crop
    if (!current) return
    setCrop(null)
    try {
      if (current.pending) {
        const fileName = `avatar.${current.pending.ext}`
        const profileDir = await getProfileDir()
        await writeFile(await join(profileDir, fileName), current.pending.bytes)

        if (avatarUrlRef.current) URL.revokeObjectURL(avatarUrlRef.current)
        avatarUrlRef.current = current.src
        setAvatarUrl(current.src)

        const oldFile = avatarFile
        setAvatarFile(fileName)
        setAvatarFrame(frame)
        await writeProfile({ avatarFile: fileName, avatarShape, avatarFrame: frame })

        if (oldFile && oldFile !== fileName) {
          const oldPath = await join(profileDir, oldFile)
          if (await exists(oldPath)) await remove(oldPath)
        }
      } else {
        setAvatarFrame(frame)
        await writeProfile({ avatarFrame: frame })
      }
      notifyProfileUpdated()
    } catch (e) {
      console.error('Ошибка сохранения аватара:', e)
    }
  }

  const handleRemoveAvatar = async () => {
    try {
      const profileDir = await getProfileDir()

      if (avatarFile) {
        const filePath = await join(profileDir, avatarFile)
        if (await exists(filePath)) await remove(filePath)
      }

      if (avatarUrlRef.current) {
        URL.revokeObjectURL(avatarUrlRef.current)
        avatarUrlRef.current = null
      }

      setAvatarUrl(null)
      setAvatarFile(null)
      setAvatarFrame(DEFAULT_FRAME)

      await writeProfile({ avatarFile: null, avatarFrame: null })
      notifyProfileUpdated()
    } catch (e) {
      console.error('Ошибка удаления аватара:', e)
    }
  }

  return (
    <>
      <h1 className="page-title">{t('settings.profile.title')}</h1>
      <p className="page-subtitle">{t('settings.profile.subtitle')}</p>

      <div className="settings-section">
        <div className="section-title">{t('settings.profile.personal')}</div>

        <div className="setting-row">
          <div className="setting-info">
            <div className="setting-name">{t('settings.profile.nickname')}</div>
            <div className="setting-desc">{t('settings.profile.nicknameDesc')}</div>
          </div>

          <div className="setting-control">
            <div style={{ display: 'flex', gap: '8px', alignItems: 'center' }}>
              <input
                type="text"
                className="input-field"
                value={nickname}
                onChange={(e) => setNickname(e.target.value)}
              />

              <button
                className={`btn ${isSaved ? 'btn-primary' : ''}`}
                onClick={handleSaveNickname}
                style={
                  isSaved
                    ? { background: 'var(--success)', color: 'var(--bg)', borderColor: 'var(--success)' }
                    : {}
                }
              >
                {isSaved ? t('common.saved') : t('common.save')}
              </button>
            </div>
          </div>
        </div>
      </div>

      <div className="settings-section">
        <div className="section-title">{t('settings.profile.avatar')}</div>

        <div className="setting-row">
          <div className="setting-info">
            <div className="setting-name">{t('settings.profile.avatarImage')}</div>
            <div className="setting-desc">{t('settings.profile.avatarDesc')}</div>
          </div>

          <div className="setting-control">
            <div className="avatar-row">
              <div className={`avatar shape-${avatarShape}`}>
                {avatarUrl ? (
                  <SafeImage src={avatarUrl} alt={t('settings.profile.avatarImage')} style={frameStyle(avatarFrame)} />
                ) : (
                  <DefaultAvatar seed={currentNickname} />
                )}
              </div>

              <div className="avatar-actions">
                <button
                  className="btn"
                  onClick={handleUploadAvatar}
                  disabled={isSavingAvatar || isProfileLoading}
                  style={isSavingAvatar || isProfileLoading ? { opacity: 0.6, cursor: 'not-allowed' } : undefined}
                >
                  <svg data-ic="upload" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                    <path d="M21 15v4a2 2 0 01-2 2H5a2 2 0 01-2-2v-4" />
                    <polyline points="17 8 12 3 7 8" />
                    <line x1="12" y1="3" x2="12" y2="15" />
                  </svg>
                  {isSavingAvatar ? t('common.loading') : t('settings.profile.upload')}
                </button>

                {avatarUrl && (
                  <button
                    className="btn"
                    onClick={() => setCrop({ src: avatarUrl, frame: avatarFrame })}
                    disabled={isSavingAvatar || isProfileLoading}
                    title={t('settings.profile.cropDesc')}
                  >
                    <svg data-ic="crop" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                      <path d="M6 2v14a2 2 0 0 0 2 2h14" />
                      <path d="M18 22V8a2 2 0 0 0-2-2H2" />
                    </svg>
                    {t('settings.profile.crop')}
                  </button>
                )}

                <button
                  className="btn btn-ghost"
                  onClick={handleRemoveAvatar}
                  disabled={!avatarUrl || isSavingAvatar || isProfileLoading}
                  style={!avatarUrl || isSavingAvatar || isProfileLoading ? { opacity: 0.5, cursor: 'not-allowed' } : undefined}
                >
                  {t('settings.profile.remove')}
                </button>
              </div>
            </div>
          </div>
        </div>

        <div className="setting-row">
          <div className="setting-info">
            <div className="setting-name">{t('settings.profile.shape')}</div>
            <div className="setting-desc">{t('settings.profile.shapeDesc')}</div>
          </div>

          <div className="setting-control">
            <div className="radio-group">
              <label className="radio-option">
                <input
                  type="radio"
                  name="avatarShape"
                  value="circle"
                  checked={avatarShape === 'circle'}
                  onChange={() => handleAvatarShapeChange('circle')}
                />
                <span className="radio-dot"></span>
                <span className="radio-label">{t('settings.profile.circle')}</span>
              </label>

              <label className="radio-option">
                <input
                  type="radio"
                  name="avatarShape"
                  value="square"
                  checked={avatarShape === 'square'}
                  onChange={() => handleAvatarShapeChange('square')}
                />
                <span className="radio-dot"></span>
                <span className="radio-label">{t('settings.profile.square')}</span>
              </label>
            </div>
          </div>
        </div>
      </div>

      <div className="settings-section">
        <div className="section-title">{t('settings.profile.looks')}</div>

        <div className="setting-row">
          <div className="setting-info">
            <div className="setting-name">{t('settings.profile.card')}</div>
            <div className="setting-desc">{t('settings.profile.cardDesc')}</div>
          </div>

          <div className="setting-control look-setting">
            <button
              className="look-thumb is-card"
              onClick={() => setLookEditor('card')}
              title={t(lookModeKey(looks?.card))}
            >
              <LookLayers look={looks?.card} />
              <span className={`look-thumb-avatar ${avatarShape}`}>
                {avatarUrl ? <SafeImage src={avatarUrl} alt="" draggable={false} style={frameStyle(avatarFrame)} /> : <DefaultAvatar seed={currentNickname} />}
              </span>
              <span className="look-thumb-lines"><i /><i /></span>
            </button>
            <button className="btn" onClick={() => setLookEditor('card')}>
              {t('settings.profile.customize')}
            </button>
          </div>
        </div>

        <div className="setting-row">
          <div className="setting-info">
            <div className="setting-name">{t('settings.profile.banner')}</div>
            <div className="setting-desc">{t('settings.profile.bannerDesc')}</div>
          </div>

          <div className="setting-control look-setting">
            <button
              className="look-thumb is-banner"
              onClick={() => setLookEditor('banner')}
              title={t(lookModeKey(looks?.banner))}
            >
              <ProfileBanner look={looks?.banner} avatarUrl={looks?.avatarUrl ?? avatarUrl} seed={currentNickname} className="look-thumb-banner" />
            </button>
            <button className="btn" onClick={() => setLookEditor('banner')}>
              {t('settings.profile.customize')}
            </button>
          </div>
        </div>

        <div className="setting-row">
          <div className="setting-info">
            <div className="setting-name">{t('profileLook.greetingRow')}</div>
            <div className="setting-desc">{t('profileLook.greetingRowDesc')}</div>
          </div>
          <div className="setting-control look-setting">
            <button className="greet-thumb" onClick={() => setGreetEditor(true)} aria-label={t('profileLook.greetingRow')}>
              <GreetingNick nickname={currentNickname || 'Playly'} gradient={greetGradient} />
            </button>
            <button className="btn" onClick={() => setGreetEditor(true)}>
              {t('settings.profile.customize')}
            </button>
          </div>
        </div>
      </div>

      <GreetingGradientEditor
        open={greetEditor}
        value={greetGradient}
        nickname={currentNickname}
        onClose={() => setGreetEditor(false)}
      />

      <ProfileLookEditor
        kind={lookEditor}
        look={(lookEditor && looks?.[lookEditor]) || LOOK_DEFAULTS[lookEditor ?? 'card']}
        nickname={currentNickname}
        avatarUrl={looks?.avatarUrl ?? avatarUrl}
        avatarShape={avatarShape}
        avatarFrame={avatarFrame}
        onClose={() => setLookEditor(null)}
      />

      <AvatarCropModal
        src={crop?.src ?? null}
        shape={avatarShape}
        initialFrame={crop?.frame}
        onCancel={handleCropCancel}
        onSave={handleCropSave}
      />
    </>
  )
}