# Disassembles part of the ROM with asmdev's 65816 disassembler (spasm.dll). The ROM is only read.
#
#   C:\Windows\SysWOW64\WindowsPowerShell\v1.0\powershell.exe -ExecutionPolicy Bypass -File docs\tools\spasmdis.ps1 `
#       "<asmdev folder>" "<rom.sfc>" 80A2E7 80A48C 0 0
#
# Start and end are CPU addresses (80A2E7 or $80:A2E7). The last two numbers are the register sizes at the start:
# m = 1 for an 8-bit accumulator, x = 1 for 8-bit index registers (both default to 1). It must be the 32-bit
# PowerShell (SysWOW64): spasm.dll is a 32-bit DLL. See spasmdis.cs for what it changes in asmdev's output.
if ([IntPtr]::Size -ne 4) {
	Write-Error "Run this with the 32-bit PowerShell: C:\Windows\SysWOW64\WindowsPowerShell\v1.0\powershell.exe"
	exit 2
}
Add-Type -Path (Join-Path $PSScriptRoot 'spasmdis.cs')
exit [SpasmDis]::Main([string[]]$args)
