/* Defaults */
String checkout_to = ''
String workspace = ''
String output = 'argus.update'

String buildNode = 'argus'

/* Git */
String credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

/* Git CM */
String devel_branch = params.DEVEL_BRANCH ? params.DEVEL_BRANCH : 'jenkins_working'
String remote = 'buic-scm:p1/project/common/telematics-cm'
Integer clone_timeout_minutes = 15

/* Push to Artifactory */
String server = params.SERVER ? params.SERVER : 'http://buic-scm-ias.automotive-wan.com/artifactory'
String repository = params.REPOSITORY ? params.REPOSITORY : 'telematics'
String folder = params.FOLDER ? params.FOLDER : 'sftp.argus-sec.com'
String sendto = params.SEND_TO ? params.SEND_TO : '07WWMGTPINT@conti.de'

node(buildNode) {
    timestamps {
        stage('Bootstrap') {
            workspace = util.get_workspace()
            checkout_to = "${workspace}/.launchers"
            checkout([
                $class: 'GitSCM',
                    branches: [[name: "${devel_branch}"]],
                    userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]],
                    extensions: [
                        [$class: 'CloneOption', depth: 0, noTags: true, reference: '', shallow: true, timeout: clone_timeout_minutes],
                        [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"],
                    ]
                ]
            )
        } /* End Bootstrap */
        try {
            stage('Fetch') {
                sh("bash ${checkout_to}/linux/argus/fetch.sh ${workspace}")
            } /* fetch */

            stage('Push') {
                sh("bash ${checkout_to}/linux/argus/push.sh ${workspace} ${server} ${repository} ${folder} ${output}")
            }

            stage('Notify') {
                if (fileExists(output)) {
                    body = readFile(output)
                    mail to: sendto,
                        body: body,
                        subject: "[Argus] updates received from ${folder}"
                } else {
                    echo 'No updates identified'
                }
            }
        } catch (err) {
            echo err.toString()
            currentBuild.result = 'FAILURE'

            /* Notify Stakeholders */
            mail body: "Check your jobs! \n${JOB_NAME}-${BUILD_NUMBER}\n${BUILD_URL}",
              subject: 'Build for ARGUS failed',
              to: sendto
        } /* catch */
    } /* End Timestamps */
} /* End Execution */
