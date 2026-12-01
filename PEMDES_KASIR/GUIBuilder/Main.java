import javafx.application.Application;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class Main extends Application {

    // Sesuaikan konfigurasi database MySQL. yang dimana database pemdes_apotek sudah dibuat sebelumnya.
    private static final String DB_URL = "jdbc:mysql://localhost:3306/pemdes_apotek?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Jakarta";
    private static final String DB_USER = "root";
    private static final String DB_PASS = "";

    // Model obat yang dibaca dari tabel obat.
    public static class Obat {
        int id;
        String kode;
        String nama;
        String satuan;
        int stok;
        BigDecimal hargaJual;

        Obat(int id, String kode, String nama, String satuan,
                int stok, BigDecimal hargaJual) {
            this.id = id;
            this.kode = kode;
            this.nama = nama;
            this.satuan = satuan;
            this.stok = stok;
            this.hargaJual = hargaJual;
        }

        @Override
        public String toString() {
            return kode + " - " + nama + " (Stok: " + stok + ")";
        }
    }

    // Model item di keranjang penjualan.
    public static class ItemPenjualan {
        Obat obat;
        int jumlah;

        ItemPenjualan(Obat obat, int jumlah) {
            this.obat = obat;
            this.jumlah = jumlah;
        }

        BigDecimal getSubtotal() {
            return obat.hargaJual.multiply(BigDecimal.valueOf(jumlah));
        }
    }

    private final ObservableList<Obat> daftarObat = FXCollections.observableArrayList();
    private final ObservableList<ItemPenjualan> keranjang = FXCollections.observableArrayList();

    private final ComboBox<Obat> cmbObat = new ComboBox<>();
    private final TextField txtJumlah = new TextField("1");
    private final TextField txtDiskon = new TextField("0");
    private final TextField txtUangDibayar = new TextField();

    private final Label lblTotal = new Label("Rp0");
    private final Label lblGrandTotal = new Label("Rp0");
    private final Label lblKembalian = new Label("Rp0");

    private final TableView<ItemPenjualan> tabelKeranjang = new TableView<>();

    @Override
    public void start(Stage stage) {
        cmbObat.setPrefWidth(390);
        cmbObat.setPromptText("Pilih obat");
        txtJumlah.setPrefWidth(100);
        txtDiskon.setPrefWidth(150);
        txtUangDibayar.setPrefWidth(150);

        // Form untuk memilih obat dan jumlahnya.
        GridPane formObat = new GridPane();
        formObat.setHgap(12);
        formObat.setVgap(10);
        formObat.setPadding(new Insets(15));
        formObat.add(new Label("Nama Obat"), 0, 0);
        formObat.add(cmbObat, 1, 0);
        formObat.add(new Label("Jumlah"), 2, 0);
        formObat.add(txtJumlah, 3, 0);

        // Tombol untuk menambahkan obat ke keranjang.
        Button btnTambah = new Button("Tambah ke Keranjang");
        btnTambah.setOnAction(e -> tambahKeKeranjang());
        formObat.add(btnTambah, 4, 0);

        // Buat kolom tabel keranjang penjualan.
        buatKolomKeranjang();

        // Tombol untuk menghapus item dari keranjang.
        Button btnHapus = new Button("Hapus Item");
        btnHapus.setOnAction(e -> hapusItem());

        // Form untuk pembayaran.
        GridPane formPembayaran = new GridPane();
        formPembayaran.setHgap(15);
        formPembayaran.setVgap(12);
        formPembayaran.setPadding(new Insets(15));

        // Label dan field untuk menampilkan total harga, diskon, grand total, uang dibayar, dan kembalian.
        formPembayaran.add(new Label("Total Harga"), 0, 0);
        formPembayaran.add(lblTotal, 1, 0);
        formPembayaran.add(new Label("Diskon (Rp)"), 0, 1);
        formPembayaran.add(txtDiskon, 1, 1);
        formPembayaran.add(new Label("Grand Total"), 2, 0);
        formPembayaran.add(lblGrandTotal, 3, 0);
        formPembayaran.add(new Label("Uang Dibayar"), 2, 1);
        formPembayaran.add(txtUangDibayar, 3, 1);
        formPembayaran.add(new Label("Kembalian"), 0, 2);
        formPembayaran.add(lblKembalian, 1, 2);

        // Tambahkan listener untuk menghitung pembayaran saat diskon atau uang dibayar berubah.
        txtDiskon.textProperty().addListener((obs, oldValue, newValue) -> hitungPembayaran());
        txtUangDibayar.textProperty().addListener((obs, oldValue, newValue) -> hitungPembayaran());

        // Tombol untuk menyimpan penjualan dan mengosongkan keranjang.
        Button btnSimpan = new Button("Simpan Penjualan");
        Button btnKosongkan = new Button("Kosongkan Keranjang");

        btnSimpan.setOnAction(e -> simpanPenjualan());
        btnKosongkan.setOnAction(e -> kosongkanKeranjang());

        HBox tombolAksi = new HBox(10, btnHapus, btnKosongkan, btnSimpan);

        // Susun semua komponen di dalam VBox utama.
        VBox root = new VBox(12,
                new Label("TRANSAKSI PENJUALAN OBAT"),
                new TitledPane("Pilih Obat", formObat),
                new Label("Keranjang Penjualan"),
                tabelKeranjang,
                tombolAksi,
                new TitledPane("Pembayaran", formPembayaran));
        root.setPadding(new Insets(15));
        VBox.setVgrow(tabelKeranjang, Priority.ALWAYS);

        stage.setTitle("Aplikasi Penjualan Apotek");
        stage.setScene(new Scene(root, 1050, 680));
        stage.show();

        loadObat();
        hitungPembayaran();
    }

    // Membuat koneksi ke database MySQL.
    private Connection getConnection() throws SQLException {
        return DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
    }

    // Mengambil data obat dari database dan menambahkannya ke daftarObat.
    private void loadObat() {
        daftarObat.clear();

        String sql = """
                SELECT id, kode_obat, nama_obat, satuan, stok, harga_jual
                FROM obat
                ORDER BY nama_obat
                """;

        try (Connection c = getConnection();
                Statement st = c.createStatement();
                ResultSet rs = st.executeQuery(sql)) {

            while (rs.next()) {
                daftarObat.add(new Obat(
                        rs.getInt("id"),
                        rs.getString("kode_obat"),
                        rs.getString("nama_obat"),
                        rs.getString("satuan"),
                        rs.getInt("stok"),
                        rs.getBigDecimal("harga_jual")));
            }

            cmbObat.setItems(daftarObat);

        } catch (SQLException e) {
            tampilkanError("Gagal memuat data obat", e);
        }
    }

    // Membuat kolom-kolom tabel keranjang penjualan.
    private void buatKolomKeranjang() {
        tabelKeranjang.setItems(keranjang);

        tabelKeranjang.getColumns().add(kolom("Kode Obat", x -> x.obat.kode, 120));
        tabelKeranjang.getColumns().add(kolom("Nama Obat", x -> x.obat.nama, 250));
        tabelKeranjang.getColumns().add(kolom("Satuan", x -> x.obat.satuan, 100));
        tabelKeranjang.getColumns().add(kolom("Jumlah", x -> String.valueOf(x.jumlah), 90));
        tabelKeranjang.getColumns().add(kolom("Harga Satuan", x -> rupiah(x.obat.hargaJual), 140));
        tabelKeranjang.getColumns().add(kolom("Subtotal", x -> rupiah(x.getSubtotal()), 150));
    }

    // Menambahkan obat ke keranjang penjualan.
    private void tambahKeKeranjang() {
        Obat obat = cmbObat.getValue();

        // Validasi input jumlah dan stok obat.
        if (obat == null) {
            peringatan("Silakan pilih obat terlebih dahulu.");
            return;
        }

        // Validasi jumlah input.
        int jumlah;
        try {
            jumlah = Integer.parseInt(txtJumlah.getText().trim());
            if (jumlah <= 0) {
                peringatan("Jumlah harus lebih dari 0.");
                return;
            }
        } catch (NumberFormatException e) {
            peringatan("Jumlah harus berupa bilangan bulat.");
            return;
        }

        int jumlahDiKeranjang = keranjang.stream()
                .filter(item -> item.obat.id == obat.id)
                .mapToInt(item -> item.jumlah)
                .sum();

        if (jumlah + jumlahDiKeranjang > obat.stok) {
            peringatan("Stok tidak mencukupi. Stok tersedia: " + obat.stok);
            return;
        }

        // Cek apakah obat sudah ada di keranjang. Jika ada, tambahkan jumlahnya; jika tidak, buat item baru.
        ItemPenjualan itemAda = keranjang.stream()
                .filter(item -> item.obat.id == obat.id)
                .findFirst()
                .orElse(null);

        if (itemAda == null) {
            keranjang.add(new ItemPenjualan(obat, jumlah));
        } else {
            itemAda.jumlah += jumlah;
        }

        tabelKeranjang.refresh();
        txtJumlah.setText("1");
        hitungPembayaran();
    }

    // Menghapus item yang dipilih dari keranjang penjualan.
    private void hapusItem() {
        ItemPenjualan dipilih = tabelKeranjang.getSelectionModel().getSelectedItem();

        if (dipilih == null) {
            peringatan("Pilih item yang ingin dihapus dari keranjang.");
            return;
        }

        keranjang.remove(dipilih);
        hitungPembayaran();
    }

    // Menghitung total harga dari semua item di keranjang.
    private BigDecimal totalHarga() {
        return keranjang.stream()
                .map(ItemPenjualan::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // Mengambil nilai diskon dari input pengguna, default ke 0 jika kosong.
    private BigDecimal nilaiDiskon() {
        String nilai = txtDiskon.getText().trim();
        if (nilai.isEmpty())
            return BigDecimal.ZERO;
        return new BigDecimal(nilai);
    }

    // Menghitung grand total setelah dikurangi diskon.
    private BigDecimal grandTotal() {
        return totalHarga().subtract(nilaiDiskon());
    }

    // Menghitung pembayaran, grand total, dan kembalian berdasarkan input pengguna.
    private void hitungPembayaran() {
        BigDecimal total = totalHarga();
        lblTotal.setText(rupiah(total));

        // Validasi diskon dan uang dibayar, serta perhitungan grand total dan kembalian.
        try {
            BigDecimal diskon = nilaiDiskon();
            if (diskon.signum() < 0 || diskon.compareTo(total) > 0) {
                lblGrandTotal.setText("Periksa diskon");
                lblKembalian.setText("Rp0");
                return;
            }

            BigDecimal grand = total.subtract(diskon);
            lblGrandTotal.setText(rupiah(grand));

            String uang = txtUangDibayar.getText().trim();
            if (uang.isEmpty()) {
                lblKembalian.setText("Rp0");
            } else {
                BigDecimal bayar = new BigDecimal(uang);
                lblKembalian.setText(rupiah(bayar.subtract(grand).max(BigDecimal.ZERO)));
            }
        } catch (NumberFormatException e) {
            lblGrandTotal.setText("Periksa angka");
            lblKembalian.setText("Rp0");
        }
    }

    // Menyimpan transaksi penjualan ke database, termasuk detail penjualan dan pengurangan stok obat.
    private void simpanPenjualan() {
        // Validasi keranjang penjualan sebelum menyimpan.
        if (keranjang.isEmpty()) {
            peringatan("Keranjang penjualan masih kosong.");
            return;
        }

        BigDecimal total = totalHarga();
        BigDecimal diskon;
        BigDecimal bayar;

        // Validasi diskon dan uang dibayar sebelum menyimpan transaksi.
        try {
            diskon = nilaiDiskon();
            bayar = new BigDecimal(txtUangDibayar.getText().trim());

            if (diskon.signum() < 0 || diskon.compareTo(total) > 0) {
                peringatan("Diskon tidak boleh negatif atau lebih besar dari total harga.");
                return;
            }

            if (bayar.compareTo(total.subtract(diskon)) < 0) {
                peringatan("Uang yang dibayarkan belum mencukupi.");
                return;
            }
        } catch (NumberFormatException e) {
            peringatan("Diskon dan uang dibayar harus berupa angka.");
            return;
        }

        // Hitung grand total dan kembalian.
        BigDecimal grand = total.subtract(diskon);
        BigDecimal kembalian = bayar.subtract(grand);
        String nomorTransaksi = "TRX-" +
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));

        String sqlPenjualan = """
                INSERT INTO penjualan
                (no_transaksi, tanggal_penjualan, total_harga, diskon,
                grand_total, uang_dibayar, kembalian)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;

        String sqlDetail = """
                INSERT INTO detail_penjualan
                (penjualan_id, obat_id, jumlah, harga_satuan, subtotal)
                VALUES (?, ?, ?, ?, ?)
                """;

        String sqlUpdateStok = """
                UPDATE obat
                SET stok = stok - ?
                WHERE id = ? AND stok >= ?
                """;

        // Gunakan transaksi database untuk memastikan konsistensi data.
        try (Connection c = getConnection()) {
            c.setAutoCommit(false);

            try {
                int idPenjualan;

                // Simpan transaksi utama.
                try (PreparedStatement ps = c.prepareStatement(
                        sqlPenjualan, Statement.RETURN_GENERATED_KEYS)) {

                    ps.setString(1, nomorTransaksi);
                    ps.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now()));
                    ps.setBigDecimal(3, total);
                    ps.setBigDecimal(4, diskon);
                    ps.setBigDecimal(5, grand);
                    ps.setBigDecimal(6, bayar);
                    ps.setBigDecimal(7, kembalian);
                    ps.executeUpdate();

                    try (ResultSet rs = ps.getGeneratedKeys()) {
                        if (!rs.next()) {
                            throw new SQLException("ID penjualan gagal dibuat.");
                        }
                        idPenjualan = rs.getInt(1);
                    }
                }

                // Simpan detail dan kurangi stok dalam transaksi database yang sama.
                try (PreparedStatement psDetail = c.prepareStatement(sqlDetail);
                        PreparedStatement psStok = c.prepareStatement(sqlUpdateStok)) {

                    for (ItemPenjualan item : keranjang) {
                        psDetail.setInt(1, idPenjualan);
                        psDetail.setInt(2, item.obat.id);
                        psDetail.setInt(3, item.jumlah);
                        psDetail.setBigDecimal(4, item.obat.hargaJual);
                        psDetail.setBigDecimal(5, item.getSubtotal());
                        psDetail.executeUpdate();

                        psStok.setInt(1, item.jumlah);
                        psStok.setInt(2, item.obat.id);
                        psStok.setInt(3, item.jumlah);

                        if (psStok.executeUpdate() == 0) {
                            throw new SQLException(
                                    "Stok obat " + item.obat.nama + " tidak mencukupi.");
                        }
                    }
                }

                c.commit();

                info("Penjualan berhasil disimpan."
                        + "\nNomor transaksi: " + nomorTransaksi
                        + "\nTotal: " + rupiah(total)
                        + "\nDiskon: " + rupiah(diskon)
                        + "\nGrand total: " + rupiah(grand)
                        + "\nKembalian: " + rupiah(kembalian));

                kosongkanKeranjang();
                loadObat();

            } catch (SQLException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(true);
            }

        } catch (SQLException e) {
            tampilkanError("Gagal menyimpan penjualan", e);
        }
    }

    // Mengosongkan keranjang penjualan dan mereset input pembayaran.
    private void kosongkanKeranjang() {
        keranjang.clear();
        txtJumlah.setText("1");
        txtDiskon.setText("0");
        txtUangDibayar.clear();
        cmbObat.getSelectionModel().clearSelection();
        tabelKeranjang.refresh();
        hitungPembayaran();
    }

    // Membuat kolom tabel dengan judul, getter untuk nilai, dan lebar kolom.
    private <T> TableColumn<T, String> kolom(
            String judul,
            java.util.function.Function<T, String> getter,
            double lebar) {

        TableColumn<T, String> col = new TableColumn<>(judul);
        col.setCellValueFactory(data -> new SimpleStringProperty(getter.apply(data.getValue())));
        col.setPrefWidth(lebar);
        return col;
    }

    // Mengubah nilai BigDecimal menjadi format mata uang Rupiah.
    private String rupiah(BigDecimal nilai) {
        return "Rp" + nilai.stripTrailingZeros().toPlainString();
    }

    // Menampilkan peringatan dengan tipe alert WARNING.
    private void peringatan(String pesan) {
        tampilkanAlert(Alert.AlertType.WARNING, "Validasi", pesan);
    }

    // Menampilkan informasi dengan tipe alert INFORMATION.
    private void info(String pesan) {
        tampilkanAlert(Alert.AlertType.INFORMATION, "Informasi", pesan);
    }

    // Menampilkan error dengan tipe alert ERROR.
    private void tampilkanError(String judul, Exception e) {
        tampilkanAlert(Alert.AlertType.ERROR, judul, e.getMessage());
    }

    // Menampilkan alert dengan tipe, judul, dan pesan yang ditentukan.
    private void tampilkanAlert(Alert.AlertType tipe, String judul, String pesan) {
        Alert alert = new Alert(tipe);
        alert.setTitle(judul);
        alert.setHeaderText(null);
        alert.setContentText(pesan);
        alert.showAndWait();
    }

    // Menjalan aplikasi JavaFX.
    public static void main(String[] args) {
        launch(args);
    }
}
