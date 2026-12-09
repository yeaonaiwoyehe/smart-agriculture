-- ============================================================================
-- 知识库时效治理：新增 authority（权威级别）/ effective_date（生效日期）/ review_due（复核到期）
--
-- 目的：政策会变，答案必须能说明"这条依据是什么性质、什么时候的、是否该复核了"。
-- 幂等：ADD COLUMN IF NOT EXISTS。
-- ============================================================================

ALTER TABLE kb_document ADD COLUMN IF NOT EXISTS authority      varchar(20);
ALTER TABLE kb_document ADD COLUMN IF NOT EXISTS effective_date date;
ALTER TABLE kb_document ADD COLUMN IF NOT EXISTS review_due     date;

-- 权威级别：政策解读(policy) / 平台制度(platform) / 农技参考(agronomy)
UPDATE kb_document SET authority = 'policy'   WHERE category = '政策补贴';
UPDATE kb_document SET authority = 'agronomy' WHERE category = '农技农艺';
UPDATE kb_document SET authority = 'platform'
 WHERE authority IS NULL;

-- 生效日期取入库日期；复核周期按权威级别设置
UPDATE kb_document SET effective_date = COALESCE(effective_date, created_time::date);
UPDATE kb_document SET review_due = effective_date
       + CASE authority WHEN 'policy' THEN 90 WHEN 'agronomy' THEN 365 ELSE 180 END;

-- ----------------------------------------------------------------------------
-- P0：把政策文档里会随政策变动的具体数字去掉，只保留流程与官方渠道
-- ----------------------------------------------------------------------------
UPDATE kb_document SET content =
 '农机购置补贴实行定额补贴，同一品目同一分档在全省范围内实行统一补贴额。补贴额由省级按品目分档测算确定，与机具实际销售价格不直接挂钩，购机价格高低不影响补贴数额。具体分档参数和补贴额度每年可能调整，请以省级农机购置补贴信息公开专栏公布的当年补贴额一览表为准。'
 WHERE doc_id = 'KB-PL-004';

UPDATE kb_document SET content =
 '一般流程为：自主选机购机并索取发票，通过农机购置补贴手机App或到县级农机部门提出申请，提交身份证明、购机发票、机具铭牌照片、银行账户等材料，县级农机部门核验机具并按规定公示，财政部门审核后将补贴资金兑付到卡（户）。线上办理渠道、公示期限和兑付时限各地不同，请以当地农机部门当年公告为准。'
 WHERE doc_id = 'KB-PL-005';

UPDATE kb_document SET content =
 '补贴申请提交后，通常可通过农机购置补贴信息公开专栏、手机App或县级农机部门窗口查询受理、核验、公示和资金兑付进度。各环节时限由地方规定，资金兑付受当地财政流程影响，不宜按固定天数预期。如长时间未更新，可向县级农业农村部门或财政部门咨询，具体渠道以当地公告为准。'
 WHERE doc_id = 'KB-PL-018';

-- 校验：三类权威级别应各有数量
SELECT authority, count(*) AS docs, min(effective_date) AS earliest, min(review_due) AS next_review
FROM kb_document GROUP BY authority ORDER BY authority;