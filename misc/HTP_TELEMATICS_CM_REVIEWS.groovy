def devel_branch = 'jenkins_working'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'
String checkoutTo
def clone_timeout_minutes = 15
String print_deviations = 'echo "Found $(wc -l report.txt) deviations"'
String filesChangedText
String coverage = 'n/a'

files_changed_key_map = [
    'python': 'FILES_CHANGED_PY',
    'shell': 'FILES_CHANGED_SH',
    'groovy': 'FILES_CHANGED_GROOVY',
]

String files_changed_file = 'files_changed.txt'
node('nodeJS')
{
    workspace = util.get_workspace()
    checkoutTo = "${workspace}/.launchers"

    stage('start') {
        sh("rm -f ${files_changed_file}")

        checkout([
            $class: 'GitSCM',
                branches: [[name: "${devel_branch}"]],
                userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]],
                extensions: [
                    [$class: 'CloneOption', depth: 0, noTags: true, reference: '', shallow: true, timeout: clone_timeout_minutes],
                    [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkoutTo}"],
                ]
            ]
        )
        /* Calculate the list of files to be inspected */
        sh("python3 ${checkoutTo}/gerrit_add_reviewers.py ${GERRIT_CHANGE_ID} ${GERRIT_PATCHSET_REVISION}")

        code_type = readProperties(file: files_changed_file)['CODE_TYPE']
        if(files_changed_key_map.containsKey(code_type)) {
            // Convert the list to a CSV line
            files_changed_key = files_changed_key_map[code_type]
            filesChangedText = readProperties(file: files_changed_file)[files_changed_key]
            filesChangedText = filesChangedText.replaceAll(',', ' ')
            echo "Parsing for ${files_changed_key}:${filesChangedText}"
        } else {
            currentBuild.result = 'UNSTABLE'
            echo "Analysis not supported for: ${code_type}"
        }

        /* Prepare the area to be analyzed */
        checkout([$class: 'GitSCM', branches: [[name: "${GERRIT_BRANCH}"]], doGenerateSubmoduleConfigurations: false, extensions: [[$class: 'CleanCheckout']], submoduleCfg: [], userRemoteConfigs: [[credentialsId: "${credentials}", url: "buic-scm:${GERRIT_PROJECT}"]]])
    }

    if (filesChangedText) {
        stage('bootstrap') {
            switch(code_type) {
                case 'python':
                    // Clean the previous results stored at both local and user directories
                    sh('rm -rf .pylint.d ~/.pylint.d')
                    sh("pylint ${filesChangedText} --exit-zero | tail -2")
                    break
                case 'shell':
                    sh("""shellcheck -f gcc \$(for f in ${filesChangedText}; do [[ -r "\${f}" ]] && echo -n "\${f} " || echo -n ; done) > report_init.txt || : """)
                    sh('echo "Found \$(wc -l report_init.txt) deviations"')
                    break
                case 'groovy':
                    /*
                     * We use '.' in case the files is not found: npm-groovy-lint has a bug whre using ',' leads to the application getting stuck
                     * --noserver: Disable de NARC server
                     * --no-insight: Disables metrics collection to a remote location
                     */
                    sh("""npm-groovy-lint --no-insight --noserver --files \$(for f in ${filesChangedText}; do [[ -r "\${f}" ]] && echo -n **/\${f}, || echo -n .; done) --output myLintResults.txt >/dev/null""")
                    sh("[[ -f myLintResults.txt ]] && grep -E '^\\s*[[:digit:]]+' myLintResults.txt > report_init.txt || touch report_init.txt")
                    sh('echo "Found \$(wc -l report_init.txt) deviations"')
                    break
                default:
                    error "code_type: ${code_type} is not supported"
            }

            /* Leave the area ready for analysis */
            sh("git fetch origin ${GERRIT_REFSPEC} && git checkout FETCH_HEAD")
        }

        stage('SCCD') {
            switch (code_type) {
                case 'python':
                    sh("pylint ${filesChangedText} --exit-zero | tee report.txt")
                    sh 'tail -2 report.txt | head -1 > score'

                    /* Check for syntax, if it fails override the base count + 1 */
                    util.check_dry_run('python', filesChangedText)

                    break
                case 'shell':
                    sh("""shellcheck \$(for f in ${filesChangedText}; do [[ -r "\${f}" ]] && echo -n "\${f} " || echo -n ; done) || :""")
                    sh("""shellcheck -f gcc \$(for f in ${filesChangedText}; do [[ -r "\${f}" ]] && echo -n "\${f} " || echo -n ; done) > report.txt || :""")
                    sh("${print_deviations}")

                    /* Check for syntax, if it fails override the base count + 1 */
                    util.check_dry_run('shell', filesChangedText, 'report_init.txt')

                    sh('echo "$(cat report_init.txt | wc -l) $(cat report.txt | wc -l)" > score')
                    break
                case 'groovy':
                    /*
                     * We use '.' in case the files is not found: npm-groovy-lint has a bug whre using ',' leads to the application getting stuck
                     * --noserver: Disable de NARC server
                     * --no-insight: Disables metrics collection to a remote location
                     */
                    sh("""npm-groovy-lint --no-insight --noserver --files \$(for f in ${filesChangedText}; do [[ -r "\${f}" ]] && echo -n **/\${f}, || echo -n .; done) --output myLintResults.txt >/dev/null""")
                    sh("grep -E '^\\s*[[:digit:]]+' myLintResults.txt | tee report.txt")
                    sh("${print_deviations}")

                    /* This dry-run needs to be calcualted */
                    /* Check for syntax, if it fails override the base count + 1 */
                    util.check_dry_run('groovy', filesChangedText, 'report_init.txt')

                    sh('echo "$(cat report_init.txt | wc -l) $(cat report.txt | wc -l)" > score')
                    break
                default:
                    error "code_type: ${code_type} is not supported"
            }
            score = readFile('score').trim()
        }
        stage('Test') {
            try {
                switch(code_type) {
                    case 'python':
                        sh('pytest --junit-xml=junit/report.xml --cov --cov-branch')
                        sh('pytest --cov --cov-branch --cov-report=xml')

                        cobertura autoUpdateHealth: false,
                                  autoUpdateStability: false,
                                  coberturaReportFile: 'coverage.xml',
                                  conditionalCoverageTargets: '70, 0, 0',
                                  failNoReports: true,
                                  failUnhealthy: false,
                                  failUnstable: false,
                                  lineCoverageTargets: '100, 80, 0',
                                  maxNumberOfBuilds: 0,
                                  methodCoverageTargets: '100, 80, 0',
                                  onlyStable: false,
                                  sourceEncoding: 'ASCII',
                                  zoomCoverageChart: true
                    default:
                        echo "Test analysis not supported for: ${code_type}"
                }  /* switch */

                /* If everything goes OK mark the coverage as 'pass' */
                coverage = 'pass'

            } catch (Exception e) {
                /* In case of any problem fail the coverage information */
                coverage = 'failed'
            } finally {
                if (fileExists('junit/report.xml')) {
                    junit 'junit/report.xml'
                }
            } /* finally */
        } /* test */
    } else {
        echo('No review mechanism is enabled')
        score = 'Your code has not been rated'
    }

    stage('evaluate')
    {
        sh("""python3 ${checkoutTo}/gerrit_add_reviewers.py ${GERRIT_CHANGE_ID} ${GERRIT_PATCHSET_REVISION} ${code_type} "${score}" "${coverage}" """)
    }

    step([$class: 'LogParserPublisher',
            failBuildOnError: true,
            projectRulePath: "${checkoutTo}/config/parsing/review",
            unstableOnWarning: true,
            useProjectRule: true,
    ])

    currentBuild.description = "${env.GERRIT_PROJECT}:${code_type}"
}
