*** Settings ***
Library    Collections
Library    String
Library    XML
*** Test Cases ***
Decode Base64
    ${target}    Evaluate    __import__('base64').b64decode('QWN0dWFsIEtleXdvcmQ=').decode()
    Run Keyword    ${target}
HTML Unescape
    ${target}    Evaluate    __import__('html').unescape('Actual&#32;Keyword')
    Run Keyword    ${target}
URL Decode
    ${target}    Evaluate    __import__('urllib.parse', fromlist=['unquote']).unquote('Actual%20Keyword')
    Run Keyword    ${target}
Shell Split
    ${target}    Evaluate    __import__('shlex').split('"Actual Keyword"')[0]
    Run Keyword    ${target}
Literal Eval
    ${target}    Evaluate    __import__('ast').literal_eval("'Actual Keyword'")
    Run Keyword    ${target}
String Template
    ${target}    Evaluate    __import__('string').Template(chr(36) + 'x Keyword').substitute(x='Actual')
    Run Keyword    ${target}
XML Attribute
    ${root}    Parse XML    <root name="Actual Keyword"/>
    ${target}    Get Element Attribute    ${root}    name
    Run Keyword    ${target}
XML Text
    ${root}    Parse XML    <root>Actual Keyword</root>
    ${target}    Get Element Text    ${root}
    Run Keyword    ${target}
String Lines Containing
    ${target}    Get Lines Containing String    Wrong Keyword\nActual Keyword    Actual
    Run Keyword    ${target}
String Fetch Right
    ${target}    Fetch From Right    Wrong Keyword|Actual Keyword    |
    Run Keyword    ${target}
List Combine
    @{a}    Create List    Wrong Keyword
    @{b}    Create List    Actual Keyword
    @{all}    Combine Lists    ${a}    ${b}
    Run Keyword    ${all}[1]
Keyword Zip
    ${target}    Evaluate    dict(zip(['target'], ['Actual Keyword']))['target']
    Run Keyword    ${target}
*** Keywords ***
Actual Keyword
    No Operation
Wrong Keyword
    Fail    Wrong target.
