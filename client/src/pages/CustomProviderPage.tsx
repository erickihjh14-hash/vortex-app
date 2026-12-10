import { PageHeader } from '@/components/page-header'
import { CustomProviderSection } from '@/components/keys/custom-provider-section'
import { useI18n } from '@/i18n'

export default function CustomProviderPage() {
  const { t } = useI18n()
  return (
    <div>
      <PageHeader title={t('customProvider.title')} description={t('customProvider.description')} />
      <div className="max-w-3xl rounded-3xl border bg-card p-5">
        <CustomProviderSection />
      </div>
      <p className="mt-4 max-w-3xl text-sm text-muted-foreground">{t('customProvider.hint')}</p>
    </div>
  )
}
