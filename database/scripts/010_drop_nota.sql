-- 010_drop_nota.sql
-- Remove a tabela de exemplo "nota" da casca generica (o modulo foi substituido pelos modulos do ParkingPro).
-- Rollback: recriar a tabela com o conteudo de 008_create_nota.sql (os dados nao sao recuperaveis sem backup).

DROP TABLE dbo.nota;
