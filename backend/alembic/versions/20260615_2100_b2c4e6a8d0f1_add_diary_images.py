"""add diaries.images

Revision ID: b2c4e6a8d0f1
Revises: 1a430a388d4c
Create Date: 2026-06-15 21:00:00.000000+00:00

说明：本项目部署链路不跑 alembic，运行时由 app.database.init_db 做幂等列迁移
（ALTER TABLE diaries ADD COLUMN IF NOT EXISTS images ...）。本迁移仅用于
保持 alembic 历史一致，供需要 `alembic upgrade head` 的环境使用。
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

# revision identifiers, used by Alembic.
revision: str = 'b2c4e6a8d0f1'
down_revision: Union[str, None] = '1a430a388d4c'
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    op.add_column(
        'diaries',
        sa.Column(
            'images',
            postgresql.JSONB(astext_type=sa.Text()),
            nullable=False,
            server_default=sa.text("'[]'::jsonb"),
        ),
    )


def downgrade() -> None:
    op.drop_column('diaries', 'images')
