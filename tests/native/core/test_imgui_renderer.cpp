#include "UI/ImGuiRenderer.h"
#include "UI/UISettings.h"
#include <cstdio>
#include <cstring>
#include <cmath>
#include <cfloat>
#include <vector>
// Link the real renderer without Android/RenderWare dependencies.
float UISettings::m_outlineSize = 0.0f;
int main() {
 ImGui::CreateContext();
 auto& io=ImGui::GetIO();
 io.IniFilename=nullptr;
 io.DisplaySize=ImVec2(800,600);
 io.DeltaTime=1.0f/60.0f;
 ImFont* f=io.Fonts->AddFontDefault();
 unsigned char* pixels; int w,h;
 io.Fonts->GetTexDataAsRGBA32(&pixels,&w,&h);
 io.Fonts->TexID=(ImTextureID)1;
 const auto sizeBefore=f->CalcTextSizeA(13,FLT_MAX,0,"HUD");
 const size_t atlasBytes=static_cast<size_t>(w)*h*4;
 std::vector<unsigned char> atlasBefore(pixels,pixels+atlasBytes);
 io.Fonts->ClearTexData();
 const bool released=!io.Fonts->TexPixelsAlpha8 && !io.Fonts->TexPixelsRGBA32;
 const bool retained=f->IsLoaded() && io.Fonts->TexID==(ImTextureID)1 &&
     f->CalcTextSizeA(13,FLT_MAX,0,"HUD").x==sizeBefore.x;
 ImGui::NewFrame();
 auto* dl=ImGui::GetBackgroundDrawList();
 ImGuiRenderer r(dl,f);
 int failures=0;
 auto check=[&](bool b,const char* msg){if(!b){std::printf("FAIL %s\n",msg);++failures;}};
 check(released,"CPU atlas pixels released");
 check(retained,"font metrics and texture ID retained");
 const char* text="Test {FFAA00}HUD";
 int start=dl->VtxBuffer.Size;
 r.drawText(ImVec2(20,20),ImColor(255,255,255),text,true);
 int count=dl->VtxBuffer.Size-start;
 start=dl->VtxBuffer.Size;
 r.drawText(ImVec2(20,40),ImColor(255,255,255),std::string(text),false);
 check(count>0 && dl->VtxBuffer.Size-start==count,"C-string / std::string equality and zero outline");
 const char* malformed="test {";
 check(r.calculateTextSizeRange(malformed,malformed+std::strlen(malformed)).x>0,"short trailing color tag");
 const char* tagged="A{FF0000}B";
 ImColor last;
 r.drawTextRange(ImVec2(20,60),ImColor(255,255,255,128),tagged,tagged+std::strlen(tagged),false,0,nullptr,&last);
 check(last.Value.x==1.0f && last.Value.y==0.0f && std::fabs(last.Value.w-128.0f/255.0f)<0.001f,"color tag alpha");
 const auto prior=dl->GetClipRectMax();
 r.pushClipRect(ImVec2(10,10),ImVec2(50,50),true);
 check(dl->GetClipRectMax().x==50.0f,"clip intersection");
 r.popClipRect();
 check(dl->GetClipRectMax().x==prior.x,"clip restore");
 start=dl->VtxBuffer.Size;
 r.drawRect(ImVec2(20,80),ImVec2(120,120),ImColor(255,255,255),true,1,4);
 check(dl->VtxBuffer.Size>start,"rounded rect");
 const char* invalid="X{GGGGGG}Y";
 check(r.calculateTextSizeRange(invalid,invalid+std::strlen(invalid)).x > r.calculateTextSize("XY").x,"invalid color tag is literal");
 r.pushClipRect(ImVec2(20,20),ImVec2(40,40),true);
 r.pushClipRect(ImVec2(0,0),ImVec2(100,100),true);
 check(dl->GetClipRectMin().x==20.0f && dl->GetClipRectMax().x==40.0f,"nested clipping");
 r.popClipRect();r.popClipRect();
 ImGui::EndFrame();
 int rebuiltW=0,rebuiltH=0;
 io.Fonts->GetTexDataAsRGBA32(&pixels,&rebuiltW,&rebuiltH);
 check(pixels && rebuiltW==w && rebuiltH==h &&
     std::memcmp(pixels,atlasBefore.data(),atlasBytes)==0,"atlas rebuild pixel equality");
 ImGui::DestroyContext();
 std::printf("Renderer checks: 11, failed: %d\n",failures);
 return failures?1:0;
}
