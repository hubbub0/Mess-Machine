# MM-ST2 (Dec 27): exports the middle of Demucs htdemucs (the network, without its spectrogram steps) to ONNX.
# MM-P237 (Dec 28): all 4 parts come out (drums, bass, other, vocals; it was drums and bass only), as htdemucs_core4.onnx.
# The app does the spectrogram in and out itself (core engine/Split.kt), checked
# against PyTorch to within 1e-6. Run by .github/workflows/split-model.yml, which puts the result on the split-model release.
import torch, sys
from demucs.pretrained import get_model
from demucs.htdemucs import HTDemucs
bag = get_model('htdemucs')
m = bag.models[0]; m.eval()
print(type(m).__name__, m.sources, m.samplerate, float(m.segment), m.nfft, m.hop_length if hasattr(m,'hop_length') else None, m.cac)
L = int(m.segment * m.samplerate)
class Core(torch.nn.Module):
    def __init__(s, m): super().__init__(); s.m = m
    def forward(s, mix, mag):
        self = s.m
        x = mag
        B, C, Fq, T = x.shape
        mean = x.mean(dim=(1, 2, 3), keepdim=True); std = x.std(dim=(1, 2, 3), keepdim=True)
        x = (x - mean) / (1e-5 + std)
        xt = mix
        meant = xt.mean(dim=(1, 2), keepdim=True); stdt = xt.std(dim=(1, 2), keepdim=True)
        xt = (xt - meant) / (1e-5 + stdt)
        saved = []; saved_t = []; lengths = []; lengths_t = []
        for idx, encode in enumerate(self.encoder):
            lengths.append(x.shape[-1]); inject = None
            if idx < len(self.tencoder):
                lengths_t.append(xt.shape[-1]); tenc = self.tencoder[idx]; xt = tenc(xt)
                if not tenc.empty: saved_t.append(xt)
                else: inject = xt
            x = encode(x, inject)
            if idx == 0 and self.freq_emb is not None:
                frs = torch.arange(x.shape[-2], device=x.device)
                emb = self.freq_emb(frs).t()[None, :, :, None].expand_as(x)
                x = x + self.freq_emb_scale * emb
            saved.append(x)
        if self.crosstransformer:
            from einops import rearrange
            if self.bottom_channels:
                b, c, f, t = x.shape
                x = rearrange(x, "b c f t-> b c (f t)"); x = self.channel_upsampler(x)
                x = rearrange(x, "b c (f t)-> b c f t", f=f); xt = self.channel_upsampler_t(xt)
            x, xt = self.crosstransformer(x, xt)
            if self.bottom_channels:
                x = rearrange(x, "b c f t-> b c (f t)"); x = self.channel_downsampler(x)
                x = rearrange(x, "b c (f t)-> b c f t", f=f); xt = self.channel_downsampler_t(xt)
        for idx, decode in enumerate(self.decoder):
            skip = saved.pop(-1); x, pre = decode(x, skip, lengths.pop(-1))
            offset = self.depth - len(self.tdecoder)
            if idx >= offset:
                tdec = self.tdecoder[idx - offset]; length_t = lengths_t.pop(-1)
                if tdec.empty:
                    pre = pre[:, :, 0]; xt, _ = tdec(pre, None, length_t)
                else:
                    skip = saved_t.pop(-1); xt, _ = tdec(xt, skip, length_t)
        S = len(self.sources)
        x = x.view(B, S, -1, Fq, T)
        x = x * std[:, None] + mean[:, None]
        xt = xt.view(B, S, -1, mix.shape[-1])
        xt = xt * stdt[:, None] + meant[:, None]
        # MM-P237: all 4 parts leave the model (drums, bass, other, vocals)
        return x, xt
core = Core(m).eval()
mix = torch.randn(1, 2, L) * 0.1
z = m._spec(mix); mag = m._magnitude(z)
print('mag', tuple(mag.shape))
with torch.no_grad():
    ref = m(mix)
    xs, xt = core(mix, mag)
    zout = m._mask(z, xs); y = m._ispec(zout, L) + xt
assert list(m.sources) == ['drums', 'bass', 'other', 'vocals'], m.sources
d = (ref - y).abs().max().item()
print('max diff vs model (all 4 parts)', d)
assert d < 1e-4, 'the exported middle does not match the model'
torch.onnx.export(core, (mix, mag), 'htdemucs_core4.onnx', input_names=['mix','mag'], output_names=['spec','wave'], opset_version=17, dynamo=False)
print('exported')
