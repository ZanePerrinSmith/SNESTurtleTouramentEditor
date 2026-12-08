// Disassembles part of a LoROM SNES ROM with asmdev's own 65816 disassembler (spasm.dll, from the asmdev install).
// Run it through spasmdis.ps1, which compiles this file in 32-bit Windows PowerShell (spasm.dll is a 32-bit DLL).
//
// asmdev's map20.dll can't be loaded on current Windows (its DLL entry point fails), so the two LoROM address
// converters it supplies are written here, the same as asmdev's Maps\map20.asm.
//
// asmdev's text is tidied as it is printed:
//  - each line starts with the CPU address (80:A2E7) instead of the file offset;
//  - $22 and $5C print as JSL and JML (asmdev prints JSR and JMP with a long address);
//  - branches print their target (asmdev prints some, such as BPL, as the raw offset: "BPL $FA").
// asmdev disassembles linearly and follows REP/SEP in that order, so after a branch target reached with other register
// sizes the immediates can be wrong: run that part again with the right m/x.
using System;
using System.ComponentModel;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;

public static class SpasmDis {
	[DllImport("kernel32", CharSet = CharSet.Unicode, SetLastError = true)] static extern IntPtr LoadLibraryW(string n);
	[DllImport("kernel32", CharSet = CharSet.Ansi)] static extern IntPtr GetProcAddress(IntPtr h, string n);
	[UnmanagedFunctionPointer(CallingConvention.Cdecl)] delegate int Dis(IntPtr rom, ref uint pos, int track, StringBuilder o);
	[UnmanagedFunctionPointer(CallingConvention.Cdecl)] delegate void Map(IntPtr pc2snes, IntPtr snes2pc);
	[UnmanagedFunctionPointer(CallingConvention.Cdecl)] delegate void SetI(int v);
	[UnmanagedFunctionPointer(CallingConvention.StdCall)] delegate uint Conv(uint a);

	static uint Off(uint a) { return ((a >> 16) & 0x7F) * 0x8000 + (a & 0x7FFF); }

	// Kept in fields so the delegates live as long as spasm.dll may call them.
	static readonly Conv toSnes = pc => ((pc & 0xFF8000) << 1) | (pc & 0x7FFF) | 0x8000;
	static readonly Conv toPc = sn => Off(sn & 0x7FFFFF);

	static IntPtr Load(string path) {
		IntPtr h = LoadLibraryW(path);
		if (h == IntPtr.Zero) {
			throw new Exception("could not load " + path + ": " + new Win32Exception(Marshal.GetLastWin32Error()).Message);
		}
		return h;
	}

	static T F<T>(IntPtr lib, string name) where T : class {
		IntPtr p = GetProcAddress(lib, name);
		if (p == IntPtr.Zero) {
			throw new Exception("spasm.dll has no export " + name);
		}
		return (T) (object) Marshal.GetDelegateForFunctionPointer(p, typeof(T));
	}

	/** asmdev prints "00A2E7:\t\tA90004\t\t\tLDA #$0400"; returns "80:A2E7  A9 00 04     LDA #$0400". */
	static string Tidy(string line, uint cpu) {
		string[] parts = line.Split(new[] {'\t'}, StringSplitOptions.RemoveEmptyEntries);
		if (parts.Length < 3) {
			return line;
		}
		string hex = parts[1].Trim(), text = parts[2].Trim();
		int op = Convert.ToInt32(hex.Substring(0, 2), 16);
		if (op == 0x22 && text.StartsWith("JSR")) {
			text = "JSL" + text.Substring(3);
		} else if (op == 0x5C && text.StartsWith("JMP")) {
			text = "JML" + text.Substring(3);
		}
		bool branch8 = (op & 0x1F) == 0x10 || op == 0x80;
		if (branch8 && hex.Length == 4) {
			int target = (int) (cpu & 0xFFFF) + 2 + (sbyte) Convert.ToByte(hex.Substring(2, 2), 16);
			text = text.Substring(0, 3) + string.Format(" ${0:X4}", target & 0xFFFF);
		}
		StringBuilder bytes = new StringBuilder();
		for (int i = 0; i + 1 < hex.Length; i += 2) {
			bytes.Append(hex, i, 2).Append(' ');
		}
		return string.Format("{0:X2}:{1:X4}  {2,-12} {3}", cpu >> 16, cpu & 0xFFFF, bytes.ToString(), text);
	}

	public static int Main(string[] a) {
		if (a.Length < 4) {
			Console.Error.WriteLine("usage: spasmdis.ps1 <asmdev folder> <rom> <start> <end> [m] [x]");
			return 2;
		}
		IntPtr spasm = Load(Path.Combine(a[0], "spasm.dll"));
		F<Map>(spasm, "@MapAddressConversionDllFunction$qpvt1")(
				Marshal.GetFunctionPointerForDelegate(toSnes), Marshal.GetFunctionPointerForDelegate(toPc));
		F<SetI>(spasm, "@set_fastrom$qi")(1);
		F<SetI>(spasm, "@set_aflag$qi")(a.Length > 4 ? int.Parse(a[4]) : 1);
		F<SetI>(spasm, "@set_xflag$qi")(a.Length > 5 ? int.Parse(a[5]) : 1);
		Dis dis = F<Dis>(spasm, "@Disassemble$qpucpulipc");

		byte[] raw = File.ReadAllBytes(a[1]);
		int skip = raw.Length % 0x8000 == 512 ? 512 : 0;
		byte[] buf = new byte[raw.Length - skip + 16];
		Array.Copy(raw, skip, buf, 0, raw.Length - skip);
		GCHandle pin = GCHandle.Alloc(buf, GCHandleType.Pinned);
		StringBuilder line = new StringBuilder(1024);
		try {
			uint start = Convert.ToUInt32(a[2].Replace("$", "").Replace(":", ""), 16);
			uint end = Convert.ToUInt32(a[3].Replace("$", "").Replace(":", ""), 16);
			uint bank = start & 0xFF0000, pos = Off(start), stop = Off(end);
			if (stop > raw.Length - skip) {
				throw new Exception("the end address is past the end of the ROM");
			}
			while (pos < stop) {
				uint before = pos;
				line.Length = 0;
				dis(pin.AddrOfPinnedObject(), ref pos, 1, line);
				if (pos <= before) {
					throw new Exception("asmdev did not advance at file offset " + before.ToString("X6"));
				}
				uint cpu = (0x80 | (before >> 15)) << 16 | 0x8000 | (before & 0x7FFF);
				Console.WriteLine(Tidy(line.ToString().TrimEnd(), cpu));
			}
		} finally {
			pin.Free();
		}
		return 0;
	}
}
