-- PACIENTAS
CREATE TABLE Pacientas (
  PacientoID     INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  Vardas         VARCHAR(100) NOT NULL,
  Pavarde        VARCHAR(100) NOT NULL,
  Miestas        VARCHAR(100),
  Gatve          VARCHAR(200),
  NamoNr         VARCHAR(20),
  BustoNr        VARCHAR(20),
  GimimoData     DATE NOT NULL,
  CONSTRAINT chk_pac_gimimo CHECK (GimimoData < CURRENT_DATE),
  CHECK (Vardas = INITCAP(Vardas)),
  CHECK (Pavarde = INITCAP(Pavarde))
);

-- GYDYTOJAS
CREATE TABLE Gydytojas (
  GydytojoID     INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  Vardas         VARCHAR(100) NOT NULL,
  Pavarde        VARCHAR(100) NOT NULL,
  Specializacija VARCHAR(100) NOT NULL DEFAULT 'Bendrosios medicinos'
);

-- PROCEDURA
CREATE TABLE Procedura (
  ProcedurosID   INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  Pavadinimas    VARCHAR(150) NOT NULL,
  TrukmeMin      INT NOT NULL,
  Kaina          NUMERIC(10,2) NOT NULL DEFAULT 0.00,
  Kabinetas      INT NOT NULL,
  CONSTRAINT chk_trukme_positive CHECK (TrukmeMin > 0),
  CONSTRAINT chk_kaina_nonneg  CHECK (Kaina >= 0)
);

-- REGISTRACIJA
CREATE TABLE Registracija (
  PacientoID     INT NOT NULL,
  VizitoData     DATE NOT NULL,
  VizitoLaikas   TIME NOT NULL,
  GydytojoID     INT NOT NULL,
  Statusas       VARCHAR(20) NOT NULL DEFAULT 'Planuota',
  PRIMARY KEY (PacientoID, VizitoData, VizitoLaikas),
  FOREIGN KEY (PacientoID) REFERENCES Pacientas(PacientoID),
  FOREIGN KEY (GydytojoID) REFERENCES Gydytojas(GydytojoID),
  CONSTRAINT chk_statusas CHECK (Statusas IN ('Planuota', 'Atlikta', 'Atšaukta'))
);
-- PROCEDURA_PACIENTAS
CREATE TABLE Procedura_Pacientas (
  ProcedurosID   INT NOT NULL,
  PacientoID     INT NOT NULL,
  ProcedurosData TIMESTAMP NOT NULL,
  PRIMARY KEY (ProcedurosID, PacientoID, ProcedurosData),
  FOREIGN KEY (ProcedurosID) REFERENCES Procedura(ProcedurosID),
  FOREIGN KEY (PacientoID) REFERENCES Pacientas(PacientoID)
);

-- Non-unique indexes for fast search
CREATE INDEX ix_registracija_vizitodata ON Registracija (VizitoData);
CREATE INDEX ix_registracija_gydytojas_data ON Registracija (GydytojoID, VizitoData, VizitoLaikas);

-- Unique index
CREATE UNIQUE INDEX ux_procedura_name_trukme ON Procedura (Pavadinimas, TrukmeMin);


-- views

-- 1) Upcoming visits for each patient with doctor details
CREATE OR REPLACE VIEW V_PacientoBesimiVizitai AS
SELECT 
    p.PacientoID, 
    p.Vardas, 
    p.Pavarde, 
    EXTRACT(YEAR FROM AGE(p.GimimoData)) AS Amzius,
    r.VizitoData, 
    r.VizitoLaikas, 
    r.Statusas,
    g.GydytojoID, 
    g.Vardas AS GydytojoVardas, 
    g.Pavarde AS GydytojoPavarde,
    g.Specializacija
FROM Registracija r
JOIN Pacientas p ON r.PacientoID = p.PacientoID
JOIN Gydytojas g ON r.GydytojoID = g.GydytojoID
WHERE r.VizitoData >= CURRENT_DATE
ORDER BY r.VizitoData, r.VizitoLaikas;

-- 2) Procedure price list with popularity info
CREATE OR REPLACE VIEW V_ProceduruKainynas AS
SELECT 
    pr.ProcedurosID,
    pr.Pavadinimas,
    pr.TrukmeMin,
    pr.Kaina,
    COUNT(pp.PacientoID) AS KiekisRegistraciju,
    COALESCE(SUM(pr.Kaina),0) AS BendraKaina
FROM Procedura pr
LEFT JOIN Procedura_Pacientas pp ON pr.ProcedurosID = pp.ProcedurosID
GROUP BY pr.ProcedurosID
ORDER BY pr.Kaina DESC;

-- Materialized view
CREATE MATERIALIZED VIEW MV_ProceduruKiekis AS
SELECT 
    pr.ProcedurosID,
    pr.Pavadinimas,
    COUNT(pp.PacientoID) AS Kiekis,
    AVG(pr.Kaina) AS VidutineKaina,
    SUM(pr.Kaina) AS BendraKaina
FROM Procedura pr
LEFT JOIN Procedura_Pacientas pp ON pr.ProcedurosID = pp.ProcedurosID
GROUP BY pr.ProcedurosID
WITH NO DATA;

-- Trigers
-- Prevent doctor double booking
CREATE OR REPLACE FUNCTION fn_prevent_doctor_double_booking()
RETURNS trigger AS $$
BEGIN
  IF EXISTS (
    SELECT 1 
    FROM Registracija r
    WHERE r.GydytojoID = NEW.GydytojoID
      AND r.VizitoData = NEW.VizitoData
      AND r.VizitoLaikas = NEW.VizitoLaikas
      AND NOT (
            r.PacientoID = NEW.PacientoID
            AND r.VizitoData = NEW.VizitoData
            AND r.VizitoLaikas = NEW.VizitoLaikas)
  ) THEN
    RAISE EXCEPTION 'Gydytojas turi uzimta laika: % %', NEW.VizitoData, NEW.VizitoLaikas;
  END IF;
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_prevent_doctor_double_booking
BEFORE INSERT OR UPDATE ON Registracija
FOR EACH ROW EXECUTE FUNCTION fn_prevent_doctor_double_booking();

-- Prevent patient double booking for procedures
CREATE OR REPLACE FUNCTION fn_prevent_procedure_double_booking()
RETURNS trigger AS $$
BEGIN
  IF EXISTS (
    SELECT 1
    FROM Procedura_Pacientas pp
    JOIN Procedura pr ON pr.ProcedurosID = pp.ProcedurosID
    WHERE pr.Kabinetas = (
            SELECT Kabinetas
            FROM Procedura
            WHERE ProcedurosID = NEW.ProcedurosID
          )
      AND NOT (
            pp.ProcedurosID = NEW.ProcedurosID
            AND pp.PacientoID = NEW.PacientoID
            AND pp.ProcedurosData = NEW.ProcedurosData
          )
      AND tstzrange(
            pp.ProcedurosData,
            pp.ProcedurosData + pr.TrukmeMin * interval '1 minute'
          ) &&
          tstzrange(
            NEW.ProcedurosData,
            NEW.ProcedurosData + (
              SELECT TrukmeMin FROM Procedura WHERE ProcedurosID = NEW.ProcedurosID
            ) * interval '1 minute'
          )
  ) THEN
    RAISE EXCEPTION 'Kabinetas jau uzimtas tuo metu';
  END IF;

  RETURN NEW;
END;
$$ LANGUAGE plpgsql;


CREATE TRIGGER trg_prevent_procedure_double_booking
BEFORE INSERT OR UPDATE ON Procedura_Pacientas
FOR EACH ROW
EXECUTE FUNCTION fn_prevent_procedure_double_booking();


-- Prevent inserting visits in the past
CREATE OR REPLACE FUNCTION fn_vizitas_ne_praeityje()
RETURNS trigger AS $$
BEGIN
  IF (NEW.VizitoData < CURRENT_DATE)
     OR (NEW.VizitoData = CURRENT_DATE AND NEW.VizitoLaikas < CURRENT_TIME)
  THEN
    RAISE EXCEPTION 'Vizito data ir laikas negali būti praeityje.';
  END IF;
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_vizitas_ne_praeityje
BEFORE INSERT OR UPDATE ON Registracija
FOR EACH ROW EXECUTE FUNCTION fn_vizitas_ne_praeityje();

-- Prevent inserting procedures in the past
CREATE OR REPLACE FUNCTION fn_procedura_ne_praeityje()
RETURNS trigger AS $$
BEGIN
  IF NEW.ProcedurosData < CURRENT_TIMESTAMP THEN
    RAISE EXCEPTION 'Procedūros data negali būti praeityje';
  END IF;
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_procedura_ne_praeityje
BEFORE INSERT OR UPDATE ON Procedura_Pacientas
FOR EACH ROW EXECUTE FUNCTION fn_procedura_ne_praeityje();


-- Doctors
INSERT INTO Gydytojas (Vardas, Pavarde, Specializacija) VALUES
  ('Jonas', 'Petraitis', 'Ortodontas'),
  ('Asta', 'Kazlauskiene', 'Endodontas');

-- Patients
INSERT INTO Pacientas (Vardas, Pavarde, GimimoData) VALUES
  ('Petras', 'Jankauskas', '1990-05-10'),
  ('Ona', 'Kazlauskiene', '1985-02-20');

-- Procedures
INSERT INTO Procedura (Pavadinimas, TrukmeMin, Kaina, Kabinetas) VALUES
  ('Burnos apziura', 30, 15.00, 101),
  ('Dantu valymas', 45, 40.00, 201);

-- Appointment
INSERT INTO Registracija (PacientoID, VizitoData, VizitoLaikas, GydytojoID)
VALUES (1, CURRENT_DATE + 1, '09:00:00', 1);

-- Patient participation in procedure
INSERT INTO Procedura_Pacientas (ProcedurosID, PacientoID, ProcedurosData)
VALUES (1, 1, (CURRENT_TIMESTAMP + INTERVAL '1 day'));

-- Refresh materialized view
REFRESH MATERIALIZED VIEW MV_ProceduruKiekis;

-- ==========================================
-- USAGE TESTS
-- ==========================================

-- SELECT * FROM V_PacientoBesimiVizitai;
-- SELECT * FROM V_ProceduruKainynas;
-- SELECT * FROM MV_ProceduruKiekis;

-- Attempt double booking (should fail)
-- INSERT INTO Registracija (PacientoID, VizitoData, VizitoLaikas, GydytojoID)
-- VALUES (2, CURRENT_DATE + 1, '09:00:00', 1);

-- Attempt patient double procedure (should fail)
-- INSERT INTO Procedura_Pacientas (ProcedurosID, PacientoID, ProcedurosData)
-- VALUES (2, 1, (CURRENT_TIMESTAMP + INTERVAL '1 day'));
