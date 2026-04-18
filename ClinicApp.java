import java.sql.*;
import java.util.Scanner;

public class ClinicApp {
    //javac -cp .;postgresql-42.7.8.jar ClinicApp.java
    //java -cp .;postgresql-42.7.8.jar ClinicApp
    private static final String URL =
            "jdbc:postgresql://localhost:5432/klinika";
    private static final String USER = "postgres";
    private static final String PASSWORD = "123";

    public static void main(String[] args) {
        try (Connection conn = DriverManager.getConnection(URL, USER, PASSWORD);
             Scanner sc = new Scanner(System.in)) {

            System.out.println("Clinic System");

            while (true) {
                System.out.println("""
                        \nChoose an action:
                        1 - View patient visits
                        2 - Register a new visit
                        3 - Change visit time
                        4 - Cancel a visit
                        5 - Register procedure for a patient
                        6 - Insert a new patient
                        7 - Insert a new doctor
                        8 - Insert a new procedure
                        9 - View procedures appointments 
                        0 - Exit
                        """);

                int choice = sc.nextInt();

                switch (choice) {
                    case 1 -> showPatientVisits(conn, sc);
                    case 2 -> registerVisit(conn, sc);
                    case 3 -> updateVisitTime(conn, sc);
                    case 4 -> deleteVisit(conn, sc);
                    case 5 -> registerProcedureTransaction(conn, sc);
                    case 6 -> insertNewPatient(conn, sc);
                    case 7 -> insertNewDoctor(conn, sc);
                    case 8 -> insertNewProcedure(conn, sc);
                    case 9 -> showProcedureVisits(conn, sc);
                    case 0 -> {
                        System.out.println("Goodbye");
                        return;
                    }
                    default -> System.out.println("Invalid choice.");
                }
            }

        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    // 1. VIEW, 2+ tables
    private static void showPatientVisits(Connection conn, Scanner sc)
            throws SQLException {

        showPatients(conn);

        System.out.print("Enter Patient ID: ");
        int pacientoId = sc.nextInt();

        PreparedStatement ps = conn.prepareStatement("""
            SELECT VizitoData, VizitoLaikas, GydytojoVardas, GydytojoPavarde, Statusas
            FROM V_PacientoBesimiVizitai
            WHERE PacientoID = ?
        """);

        ps.setInt(1, pacientoId);
        ResultSet rs = ps.executeQuery();

        System.out.println("\nPatient Visits:");
        while (rs.next()) {
            System.out.printf(
                    "%s %s | Doctor: %s %s | Status: %s%n",
                    rs.getDate("VizitoData"),
                    rs.getTime("VizitoLaikas"),
                    rs.getString("GydytojoVardas"),
                    rs.getString("GydytojoPavarde"),
                    rs.getString("Statusas")
            );
        }
    }

    // 2. INSERT (domain action)
    private static void registerVisit(Connection conn, Scanner sc)
            throws SQLException {

        showPatients(conn);
        System.out.print("Patient ID: ");
        int pacientoId = sc.nextInt();

        showDoctors(conn);
        System.out.print("Doctor ID: ");
        int gydytojoId = sc.nextInt();

        System.out.print("Visit date (YYYY-MM-DD): ");
        String data = sc.next();

        System.out.print("Visit time (HH:MM): ");
        String laikas = sc.next();

        PreparedStatement ps = conn.prepareStatement("""
            INSERT INTO Registracija
            (PacientoID, VizitoData, VizitoLaikas, GydytojoID)
            VALUES (?, ?, ?, ?)
        """);

        ps.setInt(1, pacientoId);
        ps.setDate(2, Date.valueOf(data));
        ps.setTime(3, Time.valueOf(laikas + ":00"));
        ps.setInt(4, gydytojoId);

        ps.executeUpdate();
        System.out.println("Visit successfully registered.");
    }

    private static void updateVisitTime(Connection conn, Scanner sc) throws SQLException {
        System.out.print("Patient ID: ");
        int pacientoId = sc.nextInt();

        System.out.print("Current date of visit (YYYY-MM-DD): ");
        String oldDate = sc.next();

        System.out.print("Current time of visit (HH:MM): ");
        String oldTime = sc.next();

        System.out.print("New date (YYYY-MM-DD): ");
        String newDate = sc.next();

        System.out.print("New time (HH:MM): ");
        String newTime = sc.next();

        PreparedStatement ps = conn.prepareStatement("""
            UPDATE Registracija
            SET VizitoData = ?, VizitoLaikas = ?
            WHERE PacientoID = ? AND VizitoData = ? AND VizitoLaikas = ?
        """);

        ps.setDate(1, Date.valueOf(newDate));          
        ps.setTime(2, Time.valueOf(newTime + ":00"));     
        ps.setInt(3, pacientoId);                         
        ps.setDate(4, Date.valueOf(oldDate));             
        ps.setTime(5, Time.valueOf(oldTime + ":00"));     

        int updated = ps.executeUpdate();
        System.out.println("Updated rows: " + updated);
    }


    // 4. Delete
    private static void deleteVisit(Connection conn, Scanner sc)
            throws SQLException {


        System.out.print("Patient ID: ");
        int pacientoId = sc.nextInt();

        System.out.print("Visit date (YYYY-MM-DD): ");
        String data = sc.next();

        System.out.print("Visit time (HH:MM): ");
        String time = sc.next();

        PreparedStatement ps = conn.prepareStatement("""
            DELETE FROM Registracija
            WHERE PacientoID = ?
              AND VizitoData = ?
              AND VizitoLaikas = ?
        """);

        ps.setInt(1, pacientoId);
        ps.setDate(2, Date.valueOf(data));
        ps.setTime(3, Time.valueOf(time + ":00"));

        int deleted = ps.executeUpdate();
        System.out.println("Cancelled visits: " + deleted);
    }

    // 5. Transaction (multiple SQL statements)
    private static void registerProcedureTransaction(Connection conn, Scanner sc)
            throws SQLException {

        showPatients(conn);
        System.out.print("Patient ID: ");
        int pacientoId = sc.nextInt();

        showProcedures(conn);
        System.out.print("Procedure ID: ");
        int procedurosId = sc.nextInt();

        System.out.print("Procedure date and time (YYYY-MM-DD HH:MM): ");
        String ts = sc.next() + " " + sc.next();

        try {
            conn.setAutoCommit(false);

            PreparedStatement ps = conn.prepareStatement("""
                INSERT INTO Procedura_Pacientas
                (ProcedurosID, PacientoID, ProcedurosData)
                VALUES (?, ?, ?)
            """);

            ps.setInt(1, procedurosId);
            ps.setInt(2, pacientoId);
            ps.setTimestamp(3, Timestamp.valueOf(ts + ":00"));

            ps.executeUpdate();
            conn.commit();

            System.out.println("Procedure successfully registered.");

        } catch (SQLException e) {
            conn.rollback();
            System.out.println("ERROR1 transaction rolled back:");
            System.out.println(e.getMessage());
        } finally {
            conn.setAutoCommit(true);
        }
    }

    // Helpers (ID listing)
    private static void showPatients(Connection conn) throws SQLException {
        Statement st = conn.createStatement();
        ResultSet rs = st.executeQuery("""
            SELECT PacientoID, Vardas, Pavarde FROM Pacientas
        """);

        System.out.println("\nPATIENTS:");
        while (rs.next()) {
            System.out.printf("%d - %s %s%n",
                    rs.getInt(1),
                    rs.getString(2),
                    rs.getString(3));
        }
    }

    private static void showDoctors(Connection conn) throws SQLException {
        Statement st = conn.createStatement();
        ResultSet rs = st.executeQuery("""
            SELECT GydytojoID, Vardas, Pavarde FROM Gydytojas
        """);

        System.out.println("\nDOCTORS:");
        while (rs.next()) {
            System.out.printf("%d - %s %s%n",
                    rs.getInt(1),
                    rs.getString(2),
                    rs.getString(3));
        }
    }

    private static void showProcedures(Connection conn) throws SQLException {
        Statement st = conn.createStatement();
        ResultSet rs = st.executeQuery("""
            SELECT ProcedurosID, Pavadinimas, Kaina, Kabinetas FROM Procedura
        """);

        System.out.println("\nPROCEDURES:");
        while (rs.next()) {
            System.out.printf("%d - %s (%.2f EUR)%n | Room: %d%n",
                    rs.getInt(1),
                    rs.getString(2),
                    rs.getDouble(3),
                    rs.getInt(4));
        }
    }
    private static void insertNewPatient(Connection conn, Scanner sc) throws SQLException {
        System.out.print("Enter patient first name: ");
        String vardas = sc.next();

        System.out.print("Enter patient last name: ");
        String pavarde = sc.next();

        System.out.print("Enter patient date of birth (YYYY-MM-DD): ");
        String gimimoData = sc.next();

        sc.nextLine();
        System.out.print("Enter patient city (optional, press Enter to skip): ");
        String miestas = sc.nextLine().trim();

        System.out.print("Enter patient street (optional, press Enter to skip): ");
        String gatve = sc.nextLine().trim();

        System.out.print("Enter house number (optional, press Enter to skip): ");
        String namoNr = sc.nextLine().trim();

        System.out.print("Enter apartment number (optional, press Enter to skip): ");
        String bustoNr = sc.nextLine().trim();

        PreparedStatement ps = conn.prepareStatement("""
            INSERT INTO Pacientas (Vardas, Pavarde, GimimoData, Miestas, Gatve, NamoNr, BustoNr)
            VALUES (?, ?, ?, ?, ?, ?, ?)
        """);

        ps.setString(1, vardas);
        ps.setString(2, pavarde);
        ps.setDate(3, Date.valueOf(gimimoData));

        // Optional fields: set NULL if empty
        ps.setString(4, miestas.isEmpty() ? null : miestas);
        ps.setString(5, gatve.isEmpty() ? null : gatve);
        ps.setString(6, namoNr.isEmpty() ? null : namoNr);
        ps.setString(7, bustoNr.isEmpty() ? null : bustoNr);

        ps.executeUpdate();
        System.out.println("New patient inserted successfully.");
    }

    private static void insertNewDoctor(Connection conn, Scanner sc) throws SQLException {
        System.out.print("Enter doctor first name: ");
        String vardas = sc.next();

        System.out.print("Enter doctor last name: ");
        String pavarde = sc.next();

        System.out.print("Enter doctor specialization (default is 'Bendrosios medicinos'): ");
        sc.nextLine();
        String specializacija = sc.nextLine().trim();

        PreparedStatement ps = conn.prepareStatement("""
            INSERT INTO Gydytojas (Vardas, Pavarde, Specializacija)
            VALUES (?, ?, ?)
        """);

        ps.setString(1, vardas);
        ps.setString(2, pavarde);
        ps.setString(3, specializacija);

        ps.executeUpdate();
        System.out.println("New doctor inserted successfully.");
    }
    private static void insertNewProcedure(Connection conn, Scanner sc) throws SQLException {
        sc.nextLine(); // consume leftover newline

        System.out.print("Enter procedure name: ");
        String pavadinimas = sc.nextLine().trim();

        System.out.print("Enter procedure duration in minutes: ");
        int trukmeMin = sc.nextInt();

        System.out.print("Enter procedure price (EUR, optional, press Enter for 0.00): ");
        sc.nextLine(); 
        String kainaInput = sc.nextLine().trim();
        double kaina = kainaInput.isEmpty() ? 0.00 : Double.parseDouble(kainaInput);

        System.out.print("Enter procedure room number: ");
        int kabinetas = sc.nextInt();

        PreparedStatement ps = conn.prepareStatement("""
            INSERT INTO Procedura (Pavadinimas, TrukmeMin, Kaina, Kabinetas)
            VALUES (?, ?, ?, ?)
        """);

        ps.setString(1, pavadinimas);
        ps.setInt(2, trukmeMin);
        ps.setDouble(3, kaina);
        ps.setInt(4, kabinetas);

        ps.executeUpdate();
        System.out.println("New procedure inserted successfully.");
    }
    // VIEW PROCEDURE VISITS
    private static void showProcedureVisits(Connection conn, Scanner sc) throws SQLException {
        // First, show the available procedures
        showProcedures(conn);

        System.out.print("Enter Procedure ID: ");
        int procedurosId = sc.nextInt();

        PreparedStatement ps = conn.prepareStatement("""
            SELECT 
                pp.PacientoID,
                p.Vardas AS PacientoVardas,
                p.Pavarde AS PacientoPavarde,
                pp.ProcedurosData,
                pr.Kabinetas
            FROM Procedura_Pacientas pp
            JOIN Pacientas p ON pp.PacientoID = p.PacientoID
            JOIN Procedura pr ON pp.ProcedurosID = pr.ProcedurosID
            WHERE pp.ProcedurosID = ?
            ORDER BY pp.ProcedurosData
        """);

        ps.setInt(1, procedurosId);
        ResultSet rs = ps.executeQuery();

        System.out.println("\nProcedure Appointments:");
        while (rs.next()) {
            System.out.printf(
                    "Patient: %s %s | Date & Time: %s | Room: %d%n",
                    rs.getString("PacientoVardas"),
                    rs.getString("PacientoPavarde"),
                    rs.getTimestamp("ProcedurosData"),
                    rs.getInt("Kabinetas")
            );
        }
    }

    
}

